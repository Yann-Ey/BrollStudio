-- Temps forts : pose des repères nommés sur la vidéo pendant l'enregistrement. Il ne coupe et ne monte rien.
-- OBS > Outils > Scripts > + > ce fichier, puis OBS > Paramètres > Raccourcis clavier > « Temps forts ».
-- À côté de la vidéo : « ... - repères.xml » pour Premiere (Fichier > Importer) et « ... - repères.txt » à lire ou à donner à une IA.
-- Avec le mod B-roll, il note aussi l'heure exacte de la vidéo : le mod s'en sert pour poser ses plans en face, dans « ... - montage.xml ».
-- Il lui dit aussi si OBS enregistre et quelle piste ne contient que le micro. Il lit ces réglages, il ne les change jamais.

local obs = obslua

local KEEP, CUT = "keep", "cut"
-- Couleurs de Premiere, écrites alpha, bleu, vert, rouge.
local YELLOW, RED, PURPLE, GREEN, ORANGE, BLUE, CYAN =
  0xFF2BA1D0, 0xFF362CD2, 0xFFB18BAF, 0xFF378671, 0xFF246FE9, 0xFFFC8D42, 0xFFD6F419
local COLOR = { [CUT] = RED, shiny = PURPLE, legendary = PURPLE, capture = GREEN, evolution = GREEN, death = ORANGE, lost = ORANGE,
  dimension = BLUE, platform = BLUE, advancement = CYAN, craft = CYAN } -- le reste en jaune

-- Deux moments du jeu aussi proches (une capture et son succès) font un seul repère.
local SAME_SCENE = 15

local settings = { before = 30, after = 30, remuxed = true }
local rec = nil -- l'enregistrement en cours
local hotkeys = {}
local last = "Aucun enregistrement marqué pour l'instant."

---------------------------------------------------------------- Calculs (sans OBS, testés dans test.lua)

local M = {}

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

-- Toute la vidéo, sans coupe, avec ses repères.
local function sequence(v, markers)
  local parts = {}
  local function add(...) parts[#parts + 1] = string.format(...) end

  local function clip(track)
    add('<clipitem id="t%d"%s><masterclipid>master-1</masterclipid><name>%s</name><enabled>TRUE</enabled><duration>%d</duration>%s<start>0</start><end>%d</end><in>0</in><out>%d</out>',
      track, track == 0 and "" or ' premiereChannelType="stereo"', M.escape(v.name), v.total, rate(v), v.total, v.total)
    add("%s", track == 0 and file_xml(v) or '<file id="file-1"/>')
    if track > 0 then add("<sourcetrack><mediatype>audio</mediatype><trackindex>%d</trackindex></sourcetrack>", track) end
    for t = 0, v.tracks * 2 do
      add('<link><linkclipref>t%d</linkclipref><mediatype>%s</mediatype><trackindex>%d</trackindex><clipindex>1</clipindex>%s</link>',
        t, t == 0 and "video" or "audio", t == 0 and 1 or t, t == 0 and "" or "<groupindex>1</groupindex>")
    end
    add("</clipitem>")
  end

  add('<sequence id="sequence-1"><name>%s</name><duration>%d</duration>%s', M.escape(v.base), v.total, rate(v))
  add("<timecode>%s<string>00:00:00:00</string><frame>0</frame><displayformat>NDF</displayformat></timecode>", rate(v))
  add("<media><video><format><samplecharacteristics>%s<width>%d</width><height>%d</height><pixelaspectratio>square</pixelaspectratio><fielddominance>none</fielddominance></samplecharacteristics></format><track>", rate(v), v.width, v.height)
  clip(0)
  add("</track></video><audio><numOutputChannels>2</numOutputChannels><format><samplecharacteristics><depth>16</depth><samplerate>48000</samplerate></samplecharacteristics></format>")
  for t = 1, v.tracks * 2 do
    add('<track currentExplodedTrackIndex="%d" totalExplodedTrackCount="2" premiereTrackType="Stereo">', (t - 1) % 2)
    clip(t)
    add("<outputchannelindex>%d</outputchannelindex></track>", (t - 1) % 2 + 1)
  end
  add("</audio></media>")
  for _, m in ipairs(markers) do
    add("<marker><name>%s</name><comment>%s</comment><in>%d</in><out>%d</out><pproColor>%.0f</pproColor></marker>",
      M.escape(m.name), m.kind == CUT and "À jeter" or "À garder", m.a, m.b, COLOR[m.kind] or YELLOW)
  end
  add("</sequence>")
  return table.concat(parts)
end

-- Borne les repères à la vidéo et les met dans l'ordre.
function M.markers(marks, total)
  local out = {}
  for _, m in ipairs(marks) do
    local a, b = math.max(0, m.a), math.min(total, m.b)
    if b > a then out[#out + 1] = { name = m.name, kind = m.kind, a = a, b = b, at = m.at and math.min(total, math.max(0, m.at)) } end
  end
  table.sort(out, function(x, y) return x.a < y.a end)
  return out
end

-- v : path, name, base, fps_num, fps_den, width, height, tracks, total (images) ; marks : liste de { kind, a, b, name, at }
function M.build(v, marks)
  return '<?xml version="1.0" encoding="UTF-8"?>\n<!DOCTYPE xmeml>\n<xmeml version="4"><project><name>'
    .. M.escape(v.base) .. "</name><children>" .. sequence(v, M.markers(marks, v.total)) .. "</children></project></xmeml>\n"
end

function M.clock(frames, v)
  local s = math.floor(frames * v.fps_den / v.fps_num + 0.5)
  return string.format("%02d:%02d:%02d", math.floor(s / 3600), math.floor(s / 60) % 60, s % 60)
end

-- La même liste en texte, avec de quoi la comprendre sans nous.
function M.text(v, marks)
  local lines = {
    "REPÈRES DE LA VIDÉO " .. v.name .. " (durée " .. M.clock(v.total, v) .. ")",
    v.started and "Début de l'enregistrement : " .. v.started or "",
    "",
    "Comment lire cette liste :",
    "- La vidéo est entière, rien n'a été coupé. Les heures sont comptées depuis son début.",
    "- GARDER : un bon moment. « action à » donne l'instant où il se passe, quand il est connu.",
    "- Le début et la fin sont posés automatiquement autour de cet instant : l'action a pu commencer plus tôt ou continuer après.",
    "  Regardez toujours ce qui suit la fin avant de couper.",
    "- JETER : un passage raté, à retirer même s'il est aussi dans un passage à garder.",
    "- Un moment absent de la liste n'est pas forcément mauvais : il n'a simplement pas été marqué.",
    "",
  }
  for _, m in ipairs(M.markers(marks, v.total)) do
    lines[#lines + 1] = string.format("%s à %s | %s | %s%s", M.clock(m.a, v), M.clock(m.b, v),
      m.kind == CUT and "JETER " or "GARDER", m.name, m.at and " | action à " .. M.clock(m.at, v) or "")
  end
  return table.concat(lines, "\n") .. "\n"
end

-- Une ligne écrite par le mod B-roll : heure en secondes, type, nom.
function M.parse(line)
  local time, kind, name = line:match("^(%d+)\t([%w_]+)\t([^\r\n]+)")
  if time then return { time = tonumber(time), kind = kind, name = name } end
end

-- Dans une manche de jeu de meurtre, deux morts de suite restent deux repères : on veut retrouver chacune.
local ALONE = { round = true, murder = true, victim = true, kill = true, body = true, action = true }

-- Ajoute un moment du jeu, ou le joint au précédent si c'est la même scène.
function M.join(marks, m, gap)
  local prev = marks[#marks]
  if prev and prev.auto and m.at - prev.at <= gap and not (ALONE[m.kind] or ALONE[prev.kind]) then
    prev.b = math.max(prev.b, m.b)
    if not prev.name:find(m.name, 1, true) then prev.name = prev.name .. " + " .. m.name end
  else
    m.auto = true
    marks[#marks + 1] = m
  end
end

-- Pour le mod B-roll, une ligne par morceau sans pause : heures de début et de fin en millisecondes, première et dernière image, fichier des repères.
function M.rush(parts, v, file)
  local lines, frame = {}, v.first or 0
  for _, p in ipairs(parts) do
    local last = frame + (p.to - p.from) * v.fps_num / v.fps_den / 1000
    lines[#lines + 1] = string.format("%.0f\t%.0f\t%.0f\t%.0f\t%s\n", p.from, p.to, frame, last, file)
    frame = last
  end
  return table.concat(lines)
end

-- L'image où l'on voit un instant passé, écrit après coup : les pauses ne sont pas dans la vidéo. Rien s'il date d'avant elle.
-- time et now : heures en millisecondes ; le dernier morceau n'a pas encore de fin.
function M.place(parts, time, now, v)
  local ms = 0
  for i, p in ipairs(parts) do
    -- L'heure du jeu est à la seconde près.
    if time < p.from then return (i > 1 or p.from - time <= 1000) and math.floor((v.first or 0) + ms * v.fps_num / v.fps_den / 1000) or nil end
    local to = p.to or now
    ms = ms + math.min(time, to) - p.from
    if time <= to then break end
  end
  return math.floor((v.first or 0) + ms * v.fps_num / v.fps_den / 1000)
end

local function has(mask, track)
  return math.floor(mask / 2 ^ track) % 2 == 1
end

-- La place, dans la vidéo, de la piste où l'on n'entend que le micro. recorded : pistes enregistrées, un bit chacune. -1 : aucune.
function M.alone(all, mic, recorded)
  local place = 0
  for track = 0, 5 do
    if has(recorded, track) then
      local only = mic and has(mic.mix, track)
      for _, s in ipairs(all) do
        if s ~= mic and not s.muted and has(s.mix, track) then only = false end
      end
      if only then return place end
      place = place + 1
    end
  end
  return -1
end

-- Le micro parmi les sources audio : celle dont le nom le dit, sinon la seule entrée de son.
-- Le même micro peut y être deux fois, une pour le live et une à part pour le montage : celle à part d'abord.
-- all : liste de { name, input (vrai pour une entrée de son), muted, mix (pistes cochées, un bit chacune) }
function M.mic(all, recorded)
  local inputs, named = {}, {}
  for _, s in ipairs(all) do
    local name = s.name:lower()
    if name:find("mic", 1, true) or name:find("voix", 1, true) or name:find("voice", 1, true) then named[#named + 1] = s end
    if s.input then inputs[#inputs + 1] = s end
  end
  for _, s in ipairs(named) do
    if M.alone(all, s, recorded) >= 0 then return s end
  end
  return named[1] or (#inputs == 1 and inputs[1] or nil)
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

-- Lua ne donne l'heure qu'à la seconde : on guette plusieurs passages à la seconde suivante avec l'horloge précise d'OBS.
local gap, best, stop

local function precise()
  return obs.os_gettime_ns() / 1e6
end

local function listen()
  best = math.max(best, os.time() * 1000 - precise())
  if precise() < stop then return end
  gap = best
  obs.remove_current_callback()
end

local function tune()
  best, stop = -math.huge, precise() + 3100
  obs.timer_add(listen, 1)
end

-- L'heure de l'ordinateur en millisecondes.
local function now_ms()
  return gap and precise() + gap or os.time() * 1000
end

local function resume()
  rec.parts[#rec.parts + 1] = { from = now_ms() }
end

local function pause()
  local part = rec.parts[#rec.parts]
  part.to = part.to or now_ms()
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
    tracks = math.max(1, tracks), marks = {}, open = {}, count = {}, parts = {}, first = frame(), total = 0, started = os.date("%Y-%m-%d %H:%M:%S") }
  resume()
end

-- Rend le nom du fichier des repères, écrit seulement s'il y en a.
local function save()
  if not rec then return end
  local folder, base, ext = M.split(rec.path)
  if base == "" then
    obs.script_log(obs.LOG_WARNING, "Chemin de la vidéo inconnu : repères non enregistrés.")
    return
  end
  -- Premiere ne lit pas le MKV : on vise la copie MP4 du même nom faite par OBS.
  if settings.remuxed and ext:lower() == "mkv" then ext = "mp4" end
  local name = base .. "." .. ext
  local v = { path = folder .. name, name = name, base = base, fps_num = rec.fps_num, fps_den = rec.fps_den,
    width = rec.width, height = rec.height, tracks = rec.tracks, total = math.max(1, rec.total), started = rec.started }
  local target = folder .. base .. " - repères"
  if #rec.marks == 0 then return target .. ".xml" end
  local done = write(target .. ".xml", M.build(v, rec.marks)) and write(target .. ".txt", M.text(v, rec.marks))
  last = done and string.format("%d repère(s) dans : %s.xml et .txt", #rec.marks, target) or "Impossible d'écrire : " .. target
  obs.script_log(obs.LOG_INFO, last)
  return done and target .. ".xml"
end

local function active()
  return rec and obs.obs_frontend_recording_active() and not obs.obs_frontend_recording_paused()
end

local function mark(kind, a, b, at)
  local name = kind == CUT and "À couper" or at and "Temps fort" or "Passage à garder"
  rec.count[name] = (rec.count[name] or 0) + 1
  rec.marks[#rec.marks + 1] = { kind = kind, a = a, b = b, at = at, name = name .. " " .. rec.count[name] }
end

-- L'instant et ce qui l'entoure, en images.
local function around(at)
  local fps = rec.fps_num / rec.fps_den
  local a, b = math.floor(at - settings.before * fps), math.floor(at + settings.after * fps)
  rec.total = math.max(rec.total, b)
  return a, b
end

local function highlight(pressed)
  if not pressed or not active() then return end
  local now = frame()
  local a, b = around(now)
  mark(KEEP, a, b, now)
  -- Écrit tout de suite : si OBS plante, les repères sont déjà sur le disque.
  save()
end

-- Le mod B-roll ajoute une ligne à ce fichier à chaque moment important du jeu.
local appdata, home = os.getenv("APPDATA"), os.getenv("HOME")
local SHARED = appdata and appdata .. "\\brollstudio\\" or (home or "") .. "/.brollstudio/"
local GAME, RUSHES, MICS, STATE = SHARED .. "reperes.txt", SHARED .. "rushs.txt", SHARED .. "micros.txt", SHARED .. "obs-etat.txt"
local read_to = 0

local function read_game()
  local f = io.open(GAME, "rb")
  if not f then read_to = 0; return end
  local size = f:seek("end")
  if size < read_to then read_to = 0 end -- le jeu a vidé son fichier
  local new = ""
  if size > read_to then
    f:seek("set", read_to)
    new = f:read("*a"):match("^.*\n") or "" -- une ligne à moitié écrite attend le prochain passage
    read_to = read_to + #new
  end
  f:close()
  if new == "" or not active() then return end
  local now, found = frame(), false
  for line in new:gmatch("[^\n]+") do
    local m = M.parse(line)
    if m then
      -- Les deux horloges sont à la seconde près : une ligne toute fraîche vient de se passer, on ne lui enlève rien.
      local at = now
      if os.time() - m.time > 1 then at = M.place(rec.parts, m.time * 1000, now_ms(), rec) end
      if at then
        local a, b = around(at)
        M.join(rec.marks, { kind = m.kind, a = a, b = b, at = at, name = m.name }, SAME_SCENE * rec.fps_num / rec.fps_den)
        found = true
      end
    end
  end
  if found then save() end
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

---------------------------------------------------------------- Pour le contrôle « Avant de tourner » du mod : OBS est seulement lu

local function sounds()
  local all, list = {}, obs.obs_enum_sources()
  for _, s in ipairs(list or {}) do
    if obs.obs_source_active(s) and bit.band(obs.obs_source_get_output_flags(s), obs.OBS_SOURCE_AUDIO) ~= 0 then
      all[#all + 1] = { name = obs.obs_source_get_name(s), muted = obs.obs_source_muted(s), mix = obs.obs_source_get_audio_mixers(s),
        input = obs.obs_source_get_unversioned_id(s):find("input_capture", 1, true) ~= nil }
    end
  end
  if list then obs.source_list_release(list) end
  return all
end

-- Les pistes cochées dans le profil pour l'enregistrement.
local function recorded()
  local config = obs.obs_frontend_get_profile_config()
  local advanced = obs.config_get_string(config, "Output", "Mode") == "Advanced"
  local mask = tonumber(obs.config_get_int(config, advanced and "AdvOut" or "SimpleOutput", "RecTracks"))
  -- Un réglage inhabituel d'OBS enregistre peut-être d'autres pistes : dans le doute, aucune.
  local real, ticked = with_output(function(output)
    local n = 0
    for i = 0, 5 do if obs.obs_output_get_audio_encoder(output, i) then n = n + 1 end end
    return n
  end) or 0, 0
  for i = 0, 5 do if has(mask, i) then ticked = ticked + 1 end end
  return (real == 0 or real == ticked) and mask or 0
end

local folder, folder_age = "", 0

local function state()
  -- Demandé rarement : OBS garde en mémoire chaque réponse à cette question.
  if folder_age % 30 == 0 then folder = obs.obs_frontend_get_current_record_output_path() or "" end
  folder_age = folder_age + 1
  local all = sounds()
  local tracks = recorded()
  local mic = M.mic(all, tracks)
  local track = M.alone(all, mic, tracks)
  if rec and track >= 0 then rec.mic = { track = track, name = mic.name } end
  local function flag(v) return v and 1 or 0 end
  write(STATE, string.format("heure\t%d\nenregistre\t%d\npause\t%d\ndossier\t%s\nmicro\t%s\nmuet\t%d\npiste\t%d\n", os.time(), flag(obs.obs_frontend_recording_active()),
    flag(obs.obs_frontend_recording_paused()), folder, mic and (mic.name:gsub("%c", " ")) or "", flag(mic and mic.muted), track))
end

-- Ajoute une ligne à un fichier du dossier commun. Sans le mod B-roll, ce dossier n'existe pas et rien n'est écrit.
local function append(path, text)
  local f = io.open(path, "ab")
  if not f then return end
  f:write(text)
  f:close()
end

local function on_event(event)
  if event == obs.OBS_FRONTEND_EVENT_RECORDING_STARTED then
    begin()
  elseif not rec then
    return
  elseif event == obs.OBS_FRONTEND_EVENT_RECORDING_PAUSED or event == obs.OBS_FRONTEND_EVENT_RECORDING_STOPPING then
    pause()
  elseif event == obs.OBS_FRONTEND_EVENT_RECORDING_UNPAUSED then
    resume()
  elseif event == obs.OBS_FRONTEND_EVENT_RECORDING_STOPPED then
    pause()
    -- La dernière image comptée n'est pas toujours écrite. Si OBS a déjà oublié son compte, on garde celui des repères.
    local count = frame()
    if count > 1 then rec.total = count - 1 end
    -- Un passage jamais refermé va jusqu'à la fin de la vidéo.
    for _, kind in ipairs({ KEEP, CUT }) do
      if rec.open[kind] then mark(kind, rec.open[kind], rec.total) end
    end
    local file = save()
    if file then
      append(RUSHES, M.rush(rec.parts, rec, file))
      if rec.mic then append(MICS, string.format("%d\t%s\t%s\n", rec.mic.track, (rec.mic.name:gsub("%c", " ")), file)) end
    end
    rec = nil
  end
end

local HOTKEYS = {
  { id = "temps_forts.moment", label = "Temps forts : garder ce moment", fn = highlight },
  { id = "temps_forts.passage", label = "Temps forts : début / fin d'un passage à garder", fn = toggle(KEEP) },
  { id = "temps_forts.couper", label = "Temps forts : début / fin d'un passage à couper", fn = toggle(CUT) },
}

function script_description()
  return "<h2>Temps forts</h2>Pose des repères nommés sur la vidéo pendant l'enregistrement.<br>Touches : Paramètres &gt; Raccourcis clavier, chercher « Temps forts ».<br>"
    .. "Dans Premiere : Fichier &gt; Importer le fichier « ... - repères.xml » posé à côté de la vidéo.<br>"
    .. "Avec le mod B-roll, les moments importants du jeu sont marqués tout seuls."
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
  obs.obs_data_set_default_int(s, "before", 30)
  obs.obs_data_set_default_int(s, "after", 30)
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
  read_game() -- ce qui date d'avant ne concerne pas cette vidéo
  obs.timer_add(read_game, 250)
  tune()
  obs.timer_add(tune, 60000)
  obs.timer_add(state, 2000)
  if obs.obs_frontend_recording_active() then
    begin()
    if obs.obs_frontend_recording_paused() then pause() end
  end
end

function script_save(s)
  for id, key in pairs(hotkeys) do
    local array = obs.obs_hotkey_save(key)
    obs.obs_data_set_array(s, id, array)
    obs.obs_data_array_release(array)
  end
end
