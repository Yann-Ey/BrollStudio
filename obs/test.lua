-- luajit test.lua [fichier.xml à écrire]
local M = dofile((arg[0]:match("^(.*/)") or "") .. "temps-forts.lua")
local function eq(got, want) assert(got == want, string.format("obtenu « %s », attendu « %s »", tostring(got), tostring(want))) end

eq(M.url("C:\\Users\\Yann E\\Vidéos\\a.mp4"), "file://localhost/C%3a/Users/Yann%20E/Vid%c3%a9os/a.mp4")
eq(M.url("/tmp/a.mp4"), "file://localhost/tmp/a.mp4")
eq(table.concat({ M.split("C:\\V\\2026.12.22 a.mkv") }, "|"), "C:\\V\\|2026.12.22 a|mkv")

local m = M.parse("1766420000\tshiny\tShiny Pikachu\r")
eq(m.time .. m.kind .. m.name, "1766420000shinyShiny Pikachu")
eq(M.parse("n'importe quoi"), nil)

-- Une capture et son succès font un seul repère, le moment suivant en fait un autre.
local marks = {}
M.join(marks, { kind = "capture", at = 1000, a = 0, b = 2000, name = "Capture Évoli" }, 900)
M.join(marks, { kind = "advancement", at = 1100, a = 100, b = 2100, name = "Succès" }, 900)
M.join(marks, { kind = "death", at = 5000, a = 4000, b = 9000, name = "Mort" }, 900)
eq(#marks, 2)
eq(marks[1].name .. marks[1].b, "Capture Évoli + Succès2100")

local v = { path = "/tmp/a & b.mp4", name = "a & b.mp4", base = "a & b", fps_num = 60, fps_den = 1, width = 1920, height = 1080, tracks = 2, total = 6000 }
marks[#marks + 1] = { kind = "cut", a = 200, b = 300, name = "À couper 1" }
local xml = M.build(v, marks)
eq(select(2, xml:gsub("<sequence ", "")), 1)
eq(select(2, xml:gsub('<file id="file%-1">', "")), 1)
eq(select(2, xml:gsub("<marker>", "")), 3)
assert(xml:find("<out>6000</out><pproColor>4280578025</pproColor>", 1, true), "la fin dépasse de la vidéo, ou mauvaise couleur")
eq(M.clock(3661 * 60, v), "01:01:01")
v.started = "2026-12-22 21:35:10"
local text = M.text(v, marks)
assert(text:find("Début de l'enregistrement : 2026-12-22 21:35:10\n", 1, true), text)
assert(text:find("00:00:00 à 00:00:35 | GARDER | Capture Évoli + Succès | action à 00:00:17", 1, true), text)
assert(text:find("00:00:03 à 00:00:05 | JETER  | À couper 1\n", 1, true), text)
-- Cinq secondes, une pause, puis deux secondes : la vidéo reprend à l'image où elle s'était arrêtée.
eq(M.rush({ { from = 1766420000250, to = 1766420005250 }, { from = 1766420065000, to = 1766420067000 } }, v, "/tmp/a - repères.xml"),
  "1766420000250\t1766420005250\t0\t300\t/tmp/a - repères.xml\n1766420065000\t1766420067000\t300\t420\t/tmp/a - repères.xml\n")
-- Écrits à la fin de la manche, les repères retrouvent leur place : 60 images par seconde, une pause d'une minute au milieu.
local parts = { { from = 10000, to = 15000 }, { from = 75000 } }
eq(M.place(parts, 12000, 90000, v), 120)
eq(M.place(parts, 40000, 90000, v), 300)
eq(M.place(parts, 76000, 90000, v), 360)
eq(M.place(parts, 9500, 90000, v), 0)
eq(M.place(parts, 2000, 90000, v), nil)
local round = {}
M.join(round, { kind = "kill", at = 1000, a = 0, b = 2000, name = "Mort de Bob" }, 900)
M.join(round, { kind = "kill", at = 1100, a = 100, b = 2100, name = "Mort d'Al" }, 900)
eq(#round, 2)
-- Pistes 2 à 6 enregistrées : le micro seul sur la piste 3 est la deuxième de la vidéo.
local game, music, voice = { name = "Jeu", input = true, mix = 3 }, { name = "Musique", input = true, mix = 9 }, { name = "Micro Wave", input = true, mix = 5 }
local all = { game, music, voice }
eq(M.mic(all, 62), voice)
eq(M.alone(all, voice, 62), 1)
game.mix = 7
eq(M.alone(all, voice, 62), -1)
game.muted = true
eq(M.alone(all, voice, 62), 1)
eq(M.alone(all, nil, 62), -1)
eq(M.mic({ game, music }, 62), nil)
eq(M.mic({ { name = "Bureau", mix = 1 }, music }, 62), music)
-- Le micro du live, mélangé au jeu, et le même à part : dans les deux sens.
local live, apart = { name = "mic / aux", input = true, mix = 3 }, { name = "Micro seul", input = true, mix = 4 }
local play = { name = "Capture de jeu", mix = 11 }
eq(M.mic({ live, play, apart }, 62), apart)
eq(M.mic({ apart, play, live }, 62), apart)
eq(M.alone({ live, play, apart }, apart, 62), 1)
eq(M.mic({ live, play, apart }, 1), live)
if arg[1] then
  local f = assert(io.open(arg[1], "wb"))
  f:write(xml)
  f:close()
end
print("OK")
