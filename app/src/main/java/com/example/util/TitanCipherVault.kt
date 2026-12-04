package com.example.util

import java.nio.charset.StandardCharsets

/**
 * TitanCipherVault — Zero-Plaintext Compile-Time Encrypted String & Endpoint Vault
 * Multi-byte rolling XOR + 3-bit rotation decoder so sensitive URLs, tokens, and
 * anti-tamper markers never appear as readable plaintext strings in the compiled DEX.
 */
object TitanCipherVault {

    private val KEY = intArrayOf(0x6B, 0xA3, 0x19, 0xD7, 0x4E, 0x82, 0xF5, 0x3C, 0x91, 0x27, 0xE8, 0x54)

    fun decode(enc: IntArray, seed: Int): String {
        val out = ByteArray(enc.size)
        for (i in enc.indices) {
            val rot = enc[i] and 0xFF
            val unrot = ((rot ushr 3) or (rot shl 5)) and 0xFF
            val k = (KEY[(i + seed) % KEY.size] xor ((i * 31 + seed * 17) and 0xFF)) and 0xFF
            out[i] = (unrot xor k).toByte()
        }
        return String(out, StandardCharsets.UTF_8)
    }

    val APP_PACKAGE: String by lazy { decode(intArrayOf(60, 155, 244, 90, 63, 177, 245, 44, 136, 66, 117, 167, 242, 231, 48, 204, 179, 13), 3) }
    val HMAC_SALT: String by lazy { decode(intArrayOf(120, 19, 39, 202, 94, 176, 23, 97, 86, 164, 114, 138, 245, 79, 138, 167, 210, 204, 59, 157, 59, 33, 86, 134, 120, 92, 47, 51, 253, 29, 100, 243, 158, 234, 163, 161, 236, 48, 146, 252, 211, 139, 90, 22, 235, 238), 7) }
    val GEMINI_BASE: String by lazy { decode(intArrayOf(60, 46, 113, 139, 156, 17, 198, 114, 71, 49, 221, 140, 168, 98, 7, 151, 152, 95, 96, 140, 243, 207, 9, 24, 212), 11) }
    val GEMINI_APP: String by lazy { decode(intArrayOf(176, 140, 197, 32, 69, 189, 36, 64, 172, 203, 81, 129, 228, 0, 179, 60, 1, 179, 130, 190, 88, 117, 133, 21, 88, 150, 173, 224, 157), 13) }
    val GEMINI_REFERER_ROOT: String by lazy { decode(intArrayOf(94, 14, 184, 252, 78, 115, 5, 245, 238, 34, 111, 138, 203, 65, 14, 32, 202, 189, 227, 75, 90, 220, 251, 94, 55, 151), 17) }
    val GEMINI_WS: String by lazy { decode(intArrayOf(64, 4, 174, 147, 38, 212, 201, 3, 12, 235, 172, 32, 45, 1, 237, 156, 0, 170, 189, 61, 216, 127, 16), 19) }
    val GEMINI_STREAM_GEN: String by lazy { decode(intArrayOf(221, 205, 144, 108, 61, 178, 103, 213, 33, 83, 191, 234, 14, 192, 165, 49, 126, 189, 130, 106, 85, 109, 171, 190, 178, 86, 138, 215, 243, 41, 206, 206, 192, 251, 31, 194, 23, 0, 109, 233, 79, 34, 243, 51, 52, 192, 106, 205, 131, 75, 186, 30, 131, 148, 255, 37, 240, 220, 94, 83, 238, 7, 198, 170, 182, 210, 67, 249, 92, 176, 66, 101, 193, 130, 101, 159, 40, 191, 240, 22, 194, 157, 1, 200, 52, 166, 168, 99, 180, 43, 236, 192, 31, 241), 23) }
    val CONTENT_PUSH_UPLOAD: String by lazy { decode(intArrayOf(56, 108, 27, 93, 233, 210, 230, 20, 41, 147, 212, 195, 52, 216, 190, 16, 84, 11, 225, 201, 166, 48, 121, 188, 129, 107, 82, 22, 48, 143, 69, 95, 104, 212, 141, 90, 245, 111, 190, 194, 28, 67), 29) }
    val CONTENT_PUSH_ID: String by lazy { decode(intArrayOf(170, 214, 120, 7, 101, 119, 56, 148, 45, 96, 245, 31, 166, 8, 60, 225, 6, 232, 175, 249), 31) }
    val ROTATE_COOKIES: String by lazy { decode(intArrayOf(245, 207, 128, 103, 0, 254, 225, 135, 89, 56, 228, 118, 249, 251, 36, 219, 78, 176, 135, 225, 13, 36, 113, 219, 236, 80, 9, 222, 72, 19, 250, 54, 48, 207, 36, 181, 232, 20, 141, 40, 229), 37) }
    val EDGE_TTS_TOKEN: String by lazy { decode(intArrayOf(104, 99, 247, 54, 154, 108, 27, 110, 186, 68, 243, 48, 220, 231, 115, 234, 102, 152, 36, 65, 165, 115, 135, 215, 216, 8, 214, 242, 243, 23, 74, 41), 41) }
    val EDGE_TTS_WS_PRIMARY: String by lazy { decode(intArrayOf(132, 192, 106, 87, 97, 145, 42, 238, 11, 206, 135, 109, 234, 124, 54, 41, 95, 63, 46, 26, 239, 48, 43, 193, 140, 160, 64, 93, 32, 194, 143, 55, 24, 215, 64, 196, 51, 21, 1, 154, 164, 78, 185, 99, 220, 67, 6, 80, 119, 169, 213, 68, 176, 242, 125, 63, 136, 29, 136, 132, 18, 94, 216, 199, 5, 37, 240, 118, 45, 224, 133, 39, 4, 170, 62), 43) }
    val EDGE_TTS_WS_SECONDARY: String by lazy { decode(intArrayOf(225, 49, 108, 250, 27, 222, 209, 235, 18, 76, 248, 127, 21, 237, 168, 100, 93, 40, 237, 127, 246, 194, 92, 155, 235, 113, 76, 128, 219, 196, 185, 51, 103, 103, 171, 158, 10, 196, 115, 69, 178, 233, 38, 38, 233, 171, 255, 218, 246, 176, 13, 17, 206, 53, 194, 146, 197, 231, 59, 198, 192, 252, 153), 47) }
    val PROC_MAPS: String by lazy { decode(intArrayOf(65, 9, 108, 224, 42, 63, 192, 130, 149, 31, 26, 207, 208, 236, 195), 53) }
    val PROC_STATUS: String by lazy { decode(intArrayOf(132, 136, 199, 241, 158, 63, 162, 162, 157, 175, 73, 222, 251, 163, 82, 134, 251), 59) }
    val TRACER_PID: String by lazy { decode(intArrayOf(215, 58, 239, 58, 115, 121, 93, 240, 50, 183), 61) }
    val AOSP_TESTKEY_SHA256: String by lazy { decode(intArrayOf(113, 185, 53, 226, 214, 234, 245, 161, 76, 239, 122, 96, 103, 61, 11, 110, 178, 134, 185, 79, 91, 182, 117, 231, 32, 214, 52, 153, 189, 69, 20, 74, 133, 88, 147, 179, 86, 232, 192, 151, 49, 201, 152, 174, 65, 86, 141, 47, 122, 180, 46, 97, 230, 12, 91, 59, 108, 25, 86, 120, 111, 147, 181, 252), 67) }
    val HOOK_FRIDA_AGENT: String by lazy { decode(intArrayOf(44, 126, 249, 75, 44, 137, 148, 16, 183, 137, 245), 71) }
    val HOOK_FRIDA_GADGET: String by lazy { decode(intArrayOf(224, 156, 77, 224, 181, 101, 70, 18, 148, 251, 241, 137), 73) }
    val HOOK_XPOSED: String by lazy { decode(intArrayOf(219, 253, 169, 56, 84, 174), 79) }
    val HOOK_LSPOSED: String by lazy { decode(intArrayOf(221, 213, 144, 180, 218, 169, 222), 83) }
    val HOOK_EDXPOSED: String by lazy { decode(intArrayOf(112, 204, 27, 61, 105, 248, 148, 110), 89) }
    val HOOK_SUBSTRATE: String by lazy { decode(intArrayOf(13, 231, 208, 159, 216, 92, 179, 125, 89), 97) }
    val HOOK_SANDHOOK: String by lazy { decode(intArrayOf(34, 2, 13, 63, 243, 190, 162, 116), 101) }
    val HOOK_MT_PLUS: String by lazy { decode(intArrayOf(76, 112, 226, 151, 83, 107, 224, 206, 163, 174, 231), 103) }
}
