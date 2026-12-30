to plural :word
  output word :word "s
end
print plural "wug

to increment :var
  make :var (thing :var) + 1
end
make "x 5
increment "x
print :x

to myadd :a :b
  local "zero
  make "zero 0
  changezero 3
  output :a + :b + :zero
end

to changezero :n
  make "zero :n
end
print myadd 3 4
