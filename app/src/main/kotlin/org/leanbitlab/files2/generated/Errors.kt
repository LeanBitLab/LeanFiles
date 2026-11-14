// @generated spec-hash:7204cb64bd2249b70252509d6b383833be4b24529379b2d8b408f4c576cf13f3 DO NOT EDIT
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
