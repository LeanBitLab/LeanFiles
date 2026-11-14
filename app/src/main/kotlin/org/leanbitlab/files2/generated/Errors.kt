// @generated spec-hash:b8c51d57543fee4fe60a686d1b7bd2fa5ffa6bf77a598f98b95b7d0445f86ebc DO NOT EDIT
package org.leanbitlab.files2.generated

object Errors {
    const val OK: Int = 0
    const val ERR_INVALID_ARG: Int = -1
    const val ERR_NOENT: Int = -2
    const val ERR_ACCES: Int = -3
    const val ERR_NOSPC: Int = -4
    const val ERR_XDEV: Int = -5
    const val ERR_EXISTS: Int = -6
    const val ERR_ROFS: Int = -7
    const val ERR_CANCELLED: Int = -8
    const val ERR_IO: Int = -9
    const val ERR_RING_FULL: Int = -10
    const val ERR_ZIP_SLIP: Int = -11
    const val ERR_SYMLINK_LOOP: Int = -12
    const val ERR_UNSUPPORTED: Int = -13

    fun nameOf(code: Int): String = when (code) {
        OK -> "OK"
        ERR_INVALID_ARG -> "ERR_INVALID_ARG"
        ERR_NOENT -> "ERR_NOENT"
        ERR_ACCES -> "ERR_ACCES"
        ERR_NOSPC -> "ERR_NOSPC"
        ERR_XDEV -> "ERR_XDEV"
        ERR_EXISTS -> "ERR_EXISTS"
        ERR_ROFS -> "ERR_ROFS"
        ERR_CANCELLED -> "ERR_CANCELLED"
        ERR_IO -> "ERR_IO"
        ERR_RING_FULL -> "ERR_RING_FULL"
        ERR_ZIP_SLIP -> "ERR_ZIP_SLIP"
        ERR_SYMLINK_LOOP -> "ERR_SYMLINK_LOOP"
        ERR_UNSUPPORTED -> "ERR_UNSUPPORTED"
        else -> "ERR_UNKNOWN($code)"
    }
}
