-- Temps forts : marque les bons moments pendant l'enregistrement, pour Premiere Pro.
-- OBS > Outils > Scripts > + > ce fichier, puis OBS > Paramètres > Raccourcis clavier > « Temps forts ».
-- À côté de la vidéo, un fichier « ... - temps forts.xml » s'ouvre dans Premiere (Fichier > Importer).

local obs = obslua

local KEEP, CUT = "keep", "cut"
local COLOR = { [KEEP] = 4281049552, [CUT] = 4281740498 } -- jaune et rouge de Premiere

local settings = { before = 20, after = 5, remuxed = true }
local rec = nil -- l'enregistrement en cours
local hotkeys = {}
local last = "Aucun enregistrement marqué pour l'instant."

---------------------------------------------------------------- Calculs (sans OBS, testés dans test.lua)

local M = {}

-- Trie, borne à la vidéo et fusionne les passages qui se touchent.
function M.merge(ranges, total)
  local sorted, out = {}, {}
  for _, r in ipairs(ranges) do
    local a, b = math.max(0, r.a), math.min(total, r.b)
    if b > a then sorted[#sorted + 1] = { a = a, b = b } end
  end
  table.sort(sorted, function(x, y) return x.a < y.a end)
  for _, r in ipairs(sorted) do
    local prev = out[#out]
    if prev and r.a <= prev.b then prev.b = math.max(prev.b, r.b) else out[#out + 1] = r end
  end
  return out
end

-- Retire les passages « cuts » des passages « ranges » (deux listes déjà fusionnées).
function M.subtract(ranges, cuts)
  local out = {}
  for _, r in ipairs(ranges) do
    local a = r.a
    for _, c in ipairs(cuts) do
      if c.b > a and c.a < r.b then
        if c.a > a then out[#out + 1] = { a = a, b = c.a } end
        a = math.max(a, c.b)
      end
    end
    if a < r.b then out[#out + 1] = { a = a, b = r.b } end
  end
  return out
end

function M.escape(s)
  return (s:gsub("&", "&amp;"):gsub("<", "&lt;"):gsub(">", "&gt;"):gsub('"', "&quot;"))
end

function M.url(path)
  local p = path:gsub("\\", "/")
  p = p:gsub("[^%w%-%._~/]", function(c) return string.format("%%%02x", c:byte()) end)
  return "file://localhost" .. (p:sub(1, 1) == "/" and "" or "/") .. p
end

function M.split(path)
  local folder, name = path:match("^(.*[/\\])([^/\\]+)$")
  if not folder then folder, name = "", path end
  local base, ext = name:match("^(.+)%.([^%.]+)$")
  return folder, base or name, ext or ""
end

local function rate(v)
  return string.format("<rate><timebase>%d</timebase><ntsc>%s</ntsc></rate>",
    math.floor(v.fps_num / v.fps_den + 0.5), v.fps_den == 1001 and "TRUE" or "FALSE")
end

local function file_xml(v)
  local audio = {}
  for _ = 1, v.tracks do
    audio[#audio + 1] = "<audio><samplecharacteristics><depth>16</depth><samplerate>48000</samplerate></samplecharacteristics><channelcount>2</channelcount></audio>"
  end
  return string.format('<file id="file-1"><name>%s</name><pathurl>%s</pathurl>%s<duration>%d</duration><media><video><samplecharacteristics>%s<width>%d</width><height>%d</height><pixelaspectratio>square</pixelaspectratio><fielddominance>none</fielddominance></samplecharacteristics></video>%s</media></file>',
    M.escape(v.name), M.url(v.path), rate(v), v.total, rate(v), v.width, v.height, table.concat(audio))
end

local function sequence(v, id, name, ranges, markers, state)
  local parts = {}
  local function add(...) parts[#parts + 1] = string.format(...) end
  local length = 0
  for _, r in ipairs(ranges) do length = length + r.b - r.a end

  local function clip(track, i, r, start)
    local kind = track == 0 and "video" or "audio"
    local attrs = track == 0 and "" or ' premiereChannelType="stereo"'
    add('<clipitem id="s%d-t%d-c%d"%s><masterclipid>master-1</masterclipid><name>%s</name><enabled>TRUE</enabled><duration>%d</duration>%s<start>%d</start><end>%d</end><in>%d</in><out>%d</out>',
      id, track, i, attrs, M.escape(v.name), v.total, rate(v), start, start + r.b - r.a, r.a, r.b)
    if state.file then add('<file id="file-1"/>') else add("%s", file_xml(v)); state.file = true end
    if track > 0 then add("<sourcetrack><mediatype>audio</mediatype><trackindex>%d</trackindex></sourcetrack>", track) end
    for t = 0, v.tracks * 2 do
      add('<link><linkclipref>s%d-t%d-c%d</linkclipref><mediatype>%s</mediatype><trackindex>%d</trackindex><clipindex>%d</clipindex>%s</link>',
        id, t, i, t == 0 and "video" or "audio", t == 0 and 1 or t, i, t == 0 and "" or "<groupindex>1</groupindex>")
    end
    add("</clipitem>")
    return kind
  end

  local function track_clips(track)
    local at = 0
    for i, r in ipairs(ranges) do
      clip(track, i, r, at)
      at = at + r.b - r.a
    end
  end

  add('<sequence id="sequence-%d"><name>%s</name><duration>%d</duration>%s', id, M.escape(name), length, rate(v))
  add("<timecode>%s<string>00:00:00:00</string><frame>0</frame><displayformat>NDF</displayformat></timecode>", rate(v))
  add("<media><video><format><samplecharacteristics>%s<width>%d</width><height>%d</height><pixelaspectratio>square</pixelaspectratio><fielddominance>none</fielddominance></samplecharacteristics></format><track>", rate(v), v.width, v.height)
  track_clips(0)
  add("</track></video><audio><numOutputChannels>2</numOutputChannels><format><samplecharacteristics><depth>16</depth><samplerate>48000</samplerate></samplecharacteristics></format>")
  for t = 1, v.tracks * 2 do
    add('<track currentExplodedTrackIndex="%d" totalExplodedTrackCount="2" premiereTrackType="Stereo">', (t - 1) % 2)
    track_clips(t)
    add("<outputchannelindex>%d</outputchannelindex></track>", (t - 1) % 2 + 1)
  end
  add("</audio></media>")
  for _, m in ipairs(markers) do
    add("<marker><name>%s</name><comment></comment><in>%d</in><out>%d</out><pproColor>%d</pproColor></marker>",
      M.escape(m.name), m.a, m.b, COLOR[m.kind])
  end
  add("</sequence>")
  return table.concat(parts)
end

-- v : path, name, fps_num, fps_den, width, height, tracks, total (images) ; marks : liste de { kind, a, b, name }
function M.build(v, marks)
  local keeps, cuts, markers = {}, {}, {}
  for _, m in ipairs(marks) do
    local a, b = math.max(0, m.a), math.min(v.total, m.b)
    if b > a then
      markers[#markers + 1] = { name = m.name, kind = m.kind, a = a, b = b }
      local list = m.kind == CUT and cuts or keeps
      list[#list + 1] = m
    end
  end
  keeps, cuts = M.merge(keeps, v.total), M.merge(cuts, v.total)
  table.sort(markers, function(x, y) return x.a < y.a end)

  local whole, state, seqs = { { a = 0, b = v.total } }, {}, {}
  seqs[1] = sequence(v, 1, v.base .. " - complet", whole, markers, state)
  local best = M.subtract(keeps, cuts)
  if #best > 0 then seqs[#seqs + 1] = sequence(v, 2, v.base .. " - temps forts", best, {}, state) end
  local clean = M.subtract(whole, cuts)
  if #cuts > 0 and #clean > 0 then seqs[#seqs + 1] = sequence(v, 3, v.base .. " - sans les coupes", clean, {}, state) end

  return '<?xml version="1.0" encoding="UTF-8"?>\n<!DOCTYPE xmeml>\n<xmeml version="4"><project><name>'
    .. M.escape(v.base) .. "</name><children>" .. table.concat(seqs, "\n") .. "</children></project></xmeml>\n"
end

if not obs then return M end -- lancé par les tests

---------------------------------------------------------------- OBS

local function write(path, text)
  -- La fonction d'OBS gère les accents dans les dossiers Windows, io.open non.
  if obs.os_quick_write_utf8_file then return obs.os_quick_write_utf8_file(path, text, #text, false) end
  local f = io.open(path, "wb")
  if not f then return false end
  f:write(text)
  f:close()
  return true
end

local function with_output(fn)
  local output = obs.obs_frontend_get_recording_output()
  if not output then return nil end
  local result = fn(output)
  obs.obs_output_release(output)
  return result
end

local function frame()
  return with_output(obs.obs_output_get_total_frames) or 0
end

local function begin()
  local video = obs.obs_video_info()
  obs.obs_get_video_info(video)
  local path, tracks = "", 0
  with_output(function(output)
    local data = obs.obs_output_get_settings(output)
    path = obs.obs_data_get_string(data, "path")
    if path == "" then path = obs.obs_data_get_string(data, "url") end
    obs.obs_data_release(data)
    for i = 0, 5 do
      if obs.obs_output_get_audio_encoder(output, i) then tracks = tracks + 1 end
    end
  end)
  rec = { path = path, fps_num = video.fps_num, fps_den = video.fps_den, width = video.output_width, height = video.output_height,
    tracks = math.max(1, tracks), marks = {}, open = {}, count = { [KEEP] = 0, [CUT] = 0 }, total = 0 }
end

local function save()
  if not rec or #rec.marks == 0 then return end
  local folder, base, ext = M.split(rec.path)
  if base == "" then
    obs.script_log(obs.LOG_WARNING, "Chemin de la vidéo inconnu : marqueurs non enregistrés.")
    return
  end
  -- Premiere ne lit pas le MKV : on vise la copie MP4 du même nom faite par OBS.
  if settings.remuxed and ext:lower() == "mkv" then ext = "mp4" end
  local name = base .. "." .. ext
  local v = { path = folder .. name, name = name, base = base, fps_num = rec.fps_num, fps_den = rec.fps_den,
    width = rec.width, height = rec.height, tracks = rec.tracks, total = math.max(1, rec.total) }
  local target = folder .. base .. " - temps forts.xml"
  if write(target, M.build(v, rec.marks)) then
    last = string.format("%d marqueur(s) dans : %s", #rec.marks, target)
  else
    last = "Impossible d'écrire : " .. target
  end
  obs.script_log(obs.LOG_INFO, last)
end

local function active()
  return rec and obs.obs_frontend_recording_active() and not obs.obs_frontend_recording_paused()
end

local function mark(kind, a, b)
  rec.count[kind] = rec.count[kind] + 1
  rec.marks[#rec.marks + 1] = { kind = kind, a = a, b = b, name = (kind == CUT and "À couper " or "Temps fort ") .. rec.count[kind] }
end

local function highlight(pressed)
  if not pressed or not active() then return end
  local now, fps = frame(), rec.fps_num / rec.fps_den
  mark(KEEP, math.floor(now - settings.before * fps), math.floor(now + settings.after * fps))
  -- Écrit tout de suite : si OBS plante, les marqueurs sont déjà sur le disque.
  rec.total = math.floor(now + settings.after * fps)
  save()
end

local function toggle(kind)
  return function(pressed)
    if not pressed or not active() then return end
    local now = frame()
    if rec.open[kind] then
      mark(kind, rec.open[kind], now)
      rec.open[kind] = nil
      rec.total = math.max(rec.total, now)
      save()
    else
      rec.open[kind] = now
      obs.script_log(obs.LOG_INFO, "Début du passage : appuyez encore pour le terminer.")
    end
  end
end

local function on_event(event)
  if event == obs.OBS_FRONTEND_EVENT_RECORDING_STARTED then
    begin()
  elseif event == obs.OBS_FRONTEND_EVENT_RECORDING_STOPPED and rec then
    rec.total = math.max(frame() - 1, 1) -- la dernière image comptée n'est pas toujours écrite
    -- Un passage jamais refermé va jusqu'à la fin de la vidéo.
    for _, kind in ipairs({ KEEP, CUT }) do
      if rec.open[kind] then mark(kind, rec.open[kind], rec.total) end
    end
    save()
    rec = nil
  end
end

local HOTKEYS = {
  { id = "temps_forts.moment", label = "Temps forts : garder ce qui vient de se passer", fn = highlight },
  { id = "temps_forts.passage", label = "Temps forts : début / fin d'un passage à garder", fn = toggle(KEEP) },
  { id = "temps_forts.couper", label = "Temps forts : début / fin d'un passage à couper", fn = toggle(CUT) },
}

function script_description()
  return "<h2>Temps forts</h2>Marque les bons moments pendant l'enregistrement.<br>Touches : Paramètres &gt; Raccourcis clavier, chercher « Temps forts ».<br>"
    .. "Dans Premiere : Fichier &gt; Importer le fichier « ... - temps forts.xml » posé à côté de la vidéo."
end

function script_properties()
  local p = obs.obs_properties_create()
  obs.obs_properties_add_int(p, "before", "Secondes gardées avant l'appui", 0, 600, 1)
  obs.obs_properties_add_int(p, "after", "Secondes gardées après l'appui", 0, 600, 1)
  obs.obs_properties_add_bool(p, "remuxed", "J'enregistre en MKV et je le convertis en MP4 (même nom)")
  obs.obs_properties_add_text(p, "status", last, obs.OBS_TEXT_INFO)
  return p
end

function script_defaults(s)
  obs.obs_data_set_default_int(s, "before", 20)
  obs.obs_data_set_default_int(s, "after", 5)
  obs.obs_data_set_default_bool(s, "remuxed", true)
end

function script_update(s)
  settings.before = obs.obs_data_get_int(s, "before")
  settings.after = obs.obs_data_get_int(s, "after")
  settings.remuxed = obs.obs_data_get_bool(s, "remuxed")
end

function script_load(s)
  for _, h in ipairs(HOTKEYS) do
    hotkeys[h.id] = obs.obs_hotkey_register_frontend(h.id, h.label, h.fn)
    local saved = obs.obs_data_get_array(s, h.id)
    obs.obs_hotkey_load(hotkeys[h.id], saved)
    obs.obs_data_array_release(saved)
  end
  obs.obs_frontend_add_event_callback(on_event)
  if obs.obs_frontend_recording_active() then begin() end
end

function script_save(s)
  for id, key in pairs(hotkeys) do
    local array = obs.obs_hotkey_save(key)
    obs.obs_data_set_array(s, id, array)
    obs.obs_data_array_release(array)
  end
end
