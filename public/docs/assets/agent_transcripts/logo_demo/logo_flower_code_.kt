to petal :size
  repeat 2 [
    repeat 60 [fd :size rt 1]
    rt 120
  ]
end

to flower :size
  repeat 12 [
    setpc hue 30 * repcount
    petal :size
    rt 30
  ]
end

setspeed 500
flower 2.5
