to nearest :these
  local "best
  make "best first :these
  foreach bf :these [if (distance ?) < (distance :best) [make "best ?]]
  output :best
end

to hunt
  local "prey
  make "prey nearest [1 2 3]
  turnto towards :prey 6
  say ifelse (distance :prey) < 60 ["yum] ["||]
  fd 3
  hunt
end

to graze
  ifelse (said 0) = "yum [run_away] [say "|| rt (random 31) - 15 fd 1]
  graze
end

to run_away
  say ifelse (distance 0) < 60 ["eek!] ["||]
  turnto (towards 0) + 180 10
  fd 3
end

to turnto :heading :most
  local "by
  make "by (modulo :heading - heading + 180 360) - 180
  if :by > :most [make "by :most]
  if :by < -:most [make "by -:most]
  rt :by
end

setscreen 600 300
wrap
tell [0 1 2 3]
pu
each [setpos list (random 600) - 300 (random 300) - 150 rt random 360]
tell [1 2 3] setpc "white setspeed 130
each [launch [graze]]
tell 0 setpc "orange setspeed 150
launch [hunt]
