slider "angle 0 120 25
slider "shrink 0.5 0.75 0.7

to tree :size
  if :size < 6 [stop]
  setpensize :size / 14 + 0.5
  fd :size
  lt :angle tree :size * :shrink
  rt 2 * :angle tree :size * :shrink
  lt :angle
  pu bk :size pd
end

ht
setpc "salmon
pu setpos [0 -120] pd
setspeed 2000
tree 80
