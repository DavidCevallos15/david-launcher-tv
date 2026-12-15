package dev.davidcevallos.launchertv

import android.graphics.Bitmap
import android.graphics.Color

/**
 * Generador nativo de códigos QR (ISO/IEC 18004, modo Byte, corrección de errores nivel M,
 * versiones 1 a 6: hasta 106 bytes UTF-8). Cero dependencias externas para mantener el APK ligero.
 */
object QrMatrix {

    // Capacidad de datos (bytes) y bloques Reed-Solomon para nivel ECC-M, versiones 1..6.
    private data class VersionSpec(
        val version: Int,
        val totalCodewords: Int,
        val ecPerBlock: Int,
        val blocks: Int,
        val alignment: IntArray,
    ) {
        val dataCodewords: Int get() = totalCodewords - ecPerBlock * blocks
        val size: Int get() = 17 + version * 4
    }

    private val SPECS = arrayOf(
        VersionSpec(1, 26, 10, 1, intArrayOf()),
        VersionSpec(2, 44, 16, 1, intArrayOf(6, 18)),
        VersionSpec(3, 70, 26, 1, intArrayOf(6, 22)),
        VersionSpec(4, 100, 18, 2, intArrayOf(6, 26)),
        VersionSpec(5, 134, 24, 2, intArrayOf(6, 30)),
        VersionSpec(6, 172, 16, 4, intArrayOf(6, 34)),
    )

    /** Genera la matriz booleana del QR (true = módulo oscuro). */
    fun encode(text: String): Array<BooleanArray> {
        val payload = text.toByteArray(Charsets.UTF_8)
        val spec = SPECS.firstOrNull { payload.size + 2 <= it.dataCodewords }
            ?: throw IllegalArgumentException("Texto demasiado largo para QR v1-v6 (${payload.size} bytes)")

        val dataBits = buildDataCodewords(payload, spec.dataCodewords)
        val finalBytes = interleaveWithEcc(dataBits, spec)
        val n = spec.size
        val modules = Array(n) { BooleanArray(n) }
        val isFunction = Array(n) { BooleanArray(n) }

        placeFunctionPatterns(modules, isFunction, spec)
        placeDataBits(modules, isFunction, finalBytes)

        // Elegir la máscara (0..7) con menor penalización visual para máxima legibilidad en cámara.
        var bestMask = 0
        var bestPenalty = Int.MAX_VALUE
        var bestMatrix = modules
        for (mask in 0..7) {
            val candidate = applyMask(modules, isFunction, mask)
            writeFormatBits(candidate, mask)
            val penalty = evaluatePenalty(candidate)
            if (penalty < bestPenalty) {
                bestPenalty = penalty
                bestMask = mask
                bestMatrix = candidate
            }
        }
        writeFormatBits(bestMatrix, bestMask)
        return bestMatrix
    }

    /** Renderiza [text] como [Bitmap] nítido con margen blanco (quiet zone de 4 módulos). */
    fun toBitmap(text: String, pixelSize: Int): Bitmap {
        val matrix = encode(text)
        val quiet = 4
        val dim = matrix.size + quiet * 2
        val scale = (pixelSize / dim).coerceAtLeast(2)
        val outSize = dim * scale
        val pixels = IntArray(outSize * outSize) { Color.WHITE }
        for (y in matrix.indices) {
            for (x in matrix.indices) {
                if (!matrix[y][x]) continue
                val startY = (y + quiet) * scale
                val startX = (x + quiet) * scale
                for (dy in 0 until scale) {
                    val rowOffset = (startY + dy) * outSize + startX
                    for (dx in 0 until scale) {
                        pixels[rowOffset + dx] = Color.BLACK
                    }
                }
            }
        }
        return Bitmap.createBitmap(pixels, outSize, outSize, Bitmap.Config.ARGB_8888)
    }

    private fun buildDataCodewords(payload: ByteArray, capacity: Int): ByteArray {
        val bits = ArrayList<Int>(capacity * 8)
        fun push(value: Int, count: Int) {
            for (i in count - 1 downTo 0) bits += (value ushr i) and 1
        }
        // Modo Byte (0100) + longitud en 8 bits (versiones 1..9)
        push(0b0100, 4)
        push(payload.size, 8)
        payload.forEach { push(it.toInt() and 0xFF, 8) }
        // Terminador (hasta 4 ceros)
        val maxBits = capacity * 8
        repeat(minOf(4, maxBits - bits.size)) { bits += 0 }
        while (bits.size % 8 != 0) bits += 0

        val out = ByteArray(capacity)
        var byteIdx = 0
        for (i in 0 until bits.size step 8) {
            var b = 0
            for (j in 0 until 8) b = (b shl 1) or bits[i + j]
            out[byteIdx++] = b.toByte()
        }
        // Bytes de relleno alternos 0xEC, 0x11
        var pad = 0
        while (byteIdx < capacity) {
            out[byteIdx++] = (if (pad++ % 2 == 0) 0xEC else 0x11).toByte()
        }
        return out
    }

    private fun interleaveWithEcc(data: ByteArray, spec: VersionSpec): ByteArray {
        val blockLen = spec.dataCodewords / spec.blocks
        val dataBlocks = Array(spec.blocks) { i ->
            data.copyOfRange(i * blockLen, (i + 1) * blockLen)
        }
        val generator = reedSolomonGenerator(spec.ecPerBlock)
        val eccBlocks = Array(spec.blocks) { i ->
            reedSolomonRemainder(dataBlocks[i], generator)
        }
        val out = ByteArray(spec.totalCodewords)
        var pos = 0
        for (i in 0 until blockLen) {
            for (b in 0 until spec.blocks) out[pos++] = dataBlocks[b][i]
        }
        for (i in 0 until spec.ecPerBlock) {
            for (b in 0 until spec.blocks) out[pos++] = eccBlocks[b][i]
        }
        return out
    }

    private fun reedSolomonGenerator(degree: Int): IntArray {
        var poly = intArrayOf(1)
        var root = 1
        repeat(degree) {
            val next = IntArray(poly.size + 1)
            for (i in poly.indices) {
                next[i] = next[i] xor poly[i]
                next[i + 1] = next[i + 1] xor gfMul(poly[i], root)
            }
            poly = next
            root = gfMul(root, 2)
        }
        return poly
    }

    private fun reedSolomonRemainder(data: ByteArray, generator: IntArray): ByteArray {
        val ecLen = generator.size - 1
        val rem = IntArray(ecLen)
        for (raw in data) {
            val factor = (raw.toInt() and 0xFF) xor rem[0]
            System.arraycopy(rem, 1, rem, 0, ecLen - 1)
            rem[ecLen - 1] = 0
            for (i in 0 until ecLen) {
                rem[i] = rem[i] xor gfMul(generator[i + 1], factor)
            }
        }
        return ByteArray(ecLen) { rem[it].toByte() }
    }

    /** Multiplicación en GF(256) con polinomio primitivo x^8 + x^4 + x^3 + x^2 + 1 (0x11D). */
    private fun gfMul(a: Int, b: Int): Int {
        var x = a
        var y = b
        var r = 0
        repeat(8) {
            if ((y and 1) != 0) r = r xor x
            val hi = x and 0x80
            x = (x shl 1) and 0xFF
            if (hi != 0) x = x xor 0x1D
            y = y ushr 1
        }
        return r
    }

    private fun placeFunctionPatterns(m: Array<BooleanArray>, fn: Array<BooleanArray>, spec: VersionSpec) {
        val n = spec.size
        fun setFn(x: Int, y: Int, dark: Boolean) {
            if (x in 0 until n && y in 0 until n) {
                m[y][x] = dark
                fn[y][x] = true
            }
        }
        // Patrones de búsqueda (3 esquinas) + separadores
        fun finder(cx: Int, cy: Int) {
            for (dy in -4..4) {
                for (dx in -4..4) {
                    val dist = maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy))
                    setFn(cx + dx, cy + dy, dist != 2 && dist != 4)
                }
            }
        }
        finder(3, 3)
        finder(n - 4, 3)
        finder(3, n - 4)

        // Patrones de alineamiento (versiones >= 2)
        val pos = spec.alignment
        for (y in pos) {
            for (x in pos) {
                if (fn[y][x]) continue
                for (dy in -2..2) {
                    for (dx in -2..2) {
                        val dist = maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy))
                        setFn(x + dx, y + dy, dist != 1)
                    }
                }
            }
        }

        // Líneas de temporización
        for (i in 8 until n - 8) {
            setFn(i, 6, i % 2 == 0)
            setFn(6, i, i % 2 == 0)
        }

        // Reservar áreas de información de formato + módulo oscuro fijo
        for (i in 0..8) {
            if (i != 6) {
                setFn(8, i, false)
                setFn(i, 8, false)
            }
        }
        for (i in 0 until 8) setFn(n - 1 - i, 8, false)
        for (i in 0 until 7) setFn(8, n - 1 - i, false)
        setFn(8, n - 8, true)
    }

    private fun placeDataBits(m: Array<BooleanArray>, fn: Array<BooleanArray>, codewords: ByteArray) {
        val n = m.size
        var bitIdx = 0
        val totalBits = codewords.size * 8
        var upward = true
        var col = n - 1
        while (col > 0) {
            if (col == 6) col-- // saltar columna de temporización
            for (step in 0 until n) {
                val row = if (upward) n - 1 - step else step
                for (dx in 0..1) {
                    val x = col - dx
                    if (fn[row][x]) continue
                    val dark = if (bitIdx < totalBits) {
                        val b = codewords[bitIdx ushr 3].toInt() and 0xFF
                        ((b ushr (7 - (bitIdx and 7))) and 1) != 0
                    } else {
                        false
                    }
                    m[row][x] = dark
                    bitIdx++
                }
            }
            upward = !upward
            col -= 2
        }
    }

    private fun applyMask(src: Array<BooleanArray>, fn: Array<BooleanArray>, mask: Int): Array<BooleanArray> {
        val n = src.size
        return Array(n) { y ->
            BooleanArray(n) { x ->
                val invert = !fn[y][x] && when (mask) {
                    0 -> (x + y) % 2 == 0
                    1 -> y % 2 == 0
                    2 -> x % 3 == 0
                    3 -> (x + y) % 3 == 0
                    4 -> ((y / 2) + (x / 3)) % 2 == 0
                    5 -> ((x * y) % 2) + ((x * y) % 3) == 0
                    6 -> (((x * y) % 2) + ((x * y) % 3)) % 2 == 0
                    else -> (((x + y) % 2) + ((x * y) % 3)) % 2 == 0
                }
                src[y][x] xor invert
            }
        }
    }

    /** Escribe los 15 bits de formato (ECC-M = 00 + mask 3 bits + BCH(15,5) XOR 0x5412). */
    private fun writeFormatBits(m: Array<BooleanArray>, mask: Int) {
        val n = m.size
        val data = (0b00 shl 3) or mask // Nivel M = 00
        var rem = data
        repeat(10) { rem = (rem shl 1) xor ((rem ushr 9) * 0x537) }
        val bits = ((data shl 10) or rem) xor 0x5412

        for (i in 0..5) m[i][8] = ((bits ushr i) and 1) != 0
        m[7][8] = ((bits ushr 6) and 1) != 0
        m[8][8] = ((bits ushr 7) and 1) != 0
        m[8][7] = ((bits ushr 8) and 1) != 0
        for (i in 9..14) m[8][14 - i] = ((bits ushr i) and 1) != 0

        for (i in 0..7) m[8][n - 1 - i] = ((bits ushr i) and 1) != 0
        for (i in 8..14) m[n - 15 + i][8] = ((bits ushr i) and 1) != 0
        m[n - 8][8] = true
    }

    private fun evaluatePenalty(m: Array<BooleanArray>): Int {
        val n = m.size
        var penalty = 0
        // Regla 1: rachas horizontales y verticales de >= 5 módulos iguales
        for (y in 0 until n) {
            var run = 1
            for (x in 1 until n) {
                if (m[y][x] == m[y][x - 1]) {
                    run++
                    if (run == 5) penalty += 3 else if (run > 5) penalty += 1
                } else {
                    run = 1
                }
            }
        }
        for (x in 0 until n) {
            var run = 1
            for (y in 1 until n) {
                if (m[y][x] == m[y - 1][x]) {
                    run++
                    if (run == 5) penalty += 3 else if (run > 5) penalty += 1
                } else {
                    run = 1
                }
            }
        }
        // Regla 2: bloques 2x2 del mismo color
        for (y in 0 until n - 1) {
            for (x in 0 until n - 1) {
                val c = m[y][x]
                if (c == m[y][x + 1] && c == m[y + 1][x] && c == m[y + 1][x + 1]) penalty += 3
            }
        }
        return penalty
    }
}
