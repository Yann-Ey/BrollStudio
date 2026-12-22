-- luajit test.lua [fichier.xml à écrire]
local M = dofile((arg[0]:match("^(.*/)") or "") .. "temps-forts.lua")
local function show(list)
  local t = {}
  for _, r in ipairs(list) do t[#t + 1] = r.a .. "-" .. r.b end
  return table.concat(t, " ")
end
local function eq(got, want) assert(got == want, string.format("obtenu « %s », attendu « %s »", got, want)) end

eq(show(M.merge({ { a = 50, b = 90 }, { a = -10, b = 20 }, { a = 15, b = 30 }, { a = 95, b = 200 } }, 100)), "0-30 50-90 95-100")
eq(show(M.merge({ { a = 120, b = 130 } }, 100)), "")
eq(show(M.subtract({ { a = 0, b = 100 } }, { { a = 10, b = 20 }, { a = 90, b = 120 } })), "0-10 20-90")
eq(show(M.subtract({ { a = 10, b = 20 } }, { { a = 0, b = 50 } })), "")
eq(M.url("C:\\Users\\Yann E\\Vidéos\\a.mp4"), "file://localhost/C%3a/Users/Yann%20E/Vid%c3%a9os/a.mp4")
eq(M.url("/tmp/a.mp4"), "file://localhost/tmp/a.mp4")
eq(table.concat({ M.split("C:\\V\\2026.12.22 a.mkv") }, "|"), "C:\\V\\|2026.12.22 a|mkv")

local v = { path = "/tmp/a & b.mp4", name = "a & b.mp4", base = "a & b", fps_num = 60, fps_den = 1, width = 1920, height = 1080, tracks = 2, total = 6000 }
local xml = M.build(v, { { kind = "keep", a = 100, b = 400, name = "Temps fort 1" }, { kind = "cut", a = 200, b = 300, name = "À couper 1" } })
local _, n = xml:gsub("<sequence ", "")
eq(n, 3)
_, n = xml:gsub('<file id="file%-1">', "")
eq(n, 1)
if arg[1] then
  local f = assert(io.open(arg[1], "wb"))
  f:write(xml)
  f:close()
end
print("OK")
