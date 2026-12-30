to chase :who
  if (distance :who) < 6 [say "|got you!| stop]
  seth towards :who
  fd 2
  chase :who
end

setscreen 300 300
tell [0 1 2 3]
each [
  pu
  rt 90 * who fd 140 rt 90 fd 140
  pd
  setpc hue 90 * who
]
setspeed 80
each [launch [chase modulo who + 1 4]]
