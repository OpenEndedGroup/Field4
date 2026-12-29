to dragon :level :turn
  if :level = 0 [fd 6 stop]
  dragon :level - 1 90
  rt :turn
  dragon :level - 1 -90
end

showstack
setpc "orange
setspeed 2000
dragon 10 90
