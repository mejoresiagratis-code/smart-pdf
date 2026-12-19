package com.mejoresiagratis.smartpdf.sign

/** La firma preparada: PNG en bytes + relación de aspecto (alto/ancho). */
data class SignatureData(
    val pngBytes: ByteArray,
    val aspectRatio: Float = 0.4f,
) {
    override fun equals(other: Any?) =
        other is SignatureData && pngBytes.contentEquals(other.pngBytes) && aspectRatio == other.aspectRatio
    override fun hashCode() = pngBytes.contentHashCode() * 31 + aspectRatio.hashCode()
}

/** Caja de recorte en porcentajes 0..100 sobre la imagen. */
data class SignatureBox(val x: Float, val y: Float, val w: Float, val h: Float) {
    val valid get() = w > 15f && h > 8f
}
