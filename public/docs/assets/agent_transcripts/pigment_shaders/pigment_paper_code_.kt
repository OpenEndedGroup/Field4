// The tooth of a sheet of cold-pressed paper 500 mm wide, from the paint engine. Try Paper.Rough.
val pixels = 1800 * 1200
val relief =
    PaintCanvas.paper(1800, aspect = 1.5, paper = Paper.ColdPress, sizeMm = 500.0, seed = 4).use { sheet ->
        sheet.drop(500.0, 330.0, WaterPaint.Clear, volumeMm3 = 1.0)
        sheet.waterMap(WaterMap.Relief)!!
    }
val mean = relief.average()
val deviation = sqrt(relief.sumOf { (it - mean).pow(2) } / pixels)

// How many standard deviations each pixel stands above the middle of the sheet.
prop<FrameBufferGroup>(tooth) = defaultBuffer { size = pixels.floats }.buffer
tooth.mapAndWrite { put(FloatArray(pixels) { ((relief[it] - mean) / deviation).toFloat() }) }
