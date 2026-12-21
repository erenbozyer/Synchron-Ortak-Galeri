package com.example.ortakgaleri.domain.model

/**
 * Pure luma (brightness) matrix used by image-quality strategies (pHash, Laplacian).
 * Row-major layout: index = y * width + x. No Android/Bitmap types leak into the domain.
 */
class LumaMatrix(
    val width: Int,
    val height: Int,
    val data: DoubleArray,
) {

    init {
        require(width > 0 && height > 0) { "LumaMatrix dimensions must be positive" }
        require(data.size == width * height) {
            "LumaMatrix data size (${data.size}) must equal width * height (${width * height})"
        }
    }

    operator fun get(x: Int, y: Int): Double {
        require(x in 0 until width) { "x=$x out of bounds [0, $width)" }
        require(y in 0 until height) { "y=$y out of bounds [0, $height)" }
        return data[y * width + x]
    }

    fun copyData(): DoubleArray = data.copyOf()

    override fun equals(other: Any?): Boolean =
        other is LumaMatrix &&
            width == other.width &&
            height == other.height &&
            data.contentEquals(other.data)

    override fun hashCode(): Int {
        var result = width
        result = 31 * result + height
        result = 31 * result + data.contentHashCode()
        return result
    }

    override fun toString(): String = "LumaMatrix(${width}x$height)"

    companion object {
        fun uniform(width: Int, height: Int, value: Double = 0.0): LumaMatrix =
            LumaMatrix(width, height, DoubleArray(width * height) { value })

        fun fromInts(width: Int, height: Int, data: IntArray): LumaMatrix =
            LumaMatrix(width, height, DoubleArray(data.size) { data[it].toDouble() })
    }
}
