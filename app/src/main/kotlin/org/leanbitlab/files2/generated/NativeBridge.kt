// @generated spec-hash:a0520f176d062dbb31eddd6bfcb454d9364b5ea58a6ffd24600511c78f6d296c DO NOT EDIT
package org.leanbitlab.files2.generated

import dalvik.annotation.optimization.CriticalNative
import java.nio.ByteBuffer

interface HostBridge {
    fun onHostCall(callId: Long, kind: Int, offset: Int, len: Int): Int
}

object BridgeConstants {
    const val REQ_ARENA_BYTES: Int = 1048576
    const val RESP_REGION_BYTES: Int = 8388608
    const val RING_SLOTS: Int = 64
    const val MAX_IN_FLIGHT: Int = 64
    const val SNAPSHOT_HEADER_VERSION: Int = 1
    const val SNAPSHOT_HEADER_BYTES: Int = 56
}

object OpCode {
    const val ECHO: Int = 1
    const val LIST_DIR: Int = 2
    const val SORT_DIR: Int = 3
    const val CANCEL: Int = 4
    const val STATS: Int = 5
    const val MKDIR: Int = 6
    const val RENAME: Int = 7
    const val DELETE_ENTRY: Int = 8
    const val TRANSFER: Int = 9
    const val SEARCH: Int = 10
    const val TRASH_ENTRY: Int = 11
    const val STAT: Int = 12
    const val HASH: Int = 13
    const val DIR_SIZE: Int = 14
    const val ARCHIVE_LIST: Int = 15
    const val ARCHIVE_EXTRACT: Int = 16
    const val ARCHIVE_CREATE: Int = 17
    const val PARSE_HTML: Int = 18
    const val ARCHIVE_EXTRACT_ENTRY: Int = 19
    const val DECRYPT_PDF: Int = 20
}

class NativeBridge {
    external fun nativeInit(
        reqArena: ByteBuffer,
        respRegion: ByteBuffer,
        wakeupPipeWriteFd: Int,
        hostCallbackObj: HostBridge,
        headerVersion: Int,
        headerBytes: Int,
    ): Long

    external fun nativeHostComplete(callId: Long, status: Int, len: Int)

    companion object {
        init {
            System.loadLibrary("lfcore")
        }

        @JvmStatic
        @CriticalNative
        external fun nativeSubmit(len: Int): Long

        @JvmStatic
        @CriticalNative
        external fun nativeRelease(reqId: Long)

        @JvmStatic
        @CriticalNative
        external fun nativeCancel(reqId: Long): Boolean
    }
}
