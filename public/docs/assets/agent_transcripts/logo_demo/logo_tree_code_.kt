to tree :size
  if :size < 12 [stop]
  fd :size
  lt 28 tree :size * 0.72
  rt 56 tree :size * 0.72
  lt 28 bk :size
end

showstack
setpc "forest
setspeed 400
pu setpos [0 -140] pd
tree 80
