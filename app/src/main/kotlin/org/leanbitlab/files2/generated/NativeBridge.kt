// @generated spec-hash:35117020e306097cc785ef19629c3c0ee76799aca4c7dc9922b247d7dbf6027a DO NOT EDIT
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
}

class NativeBridge {
    external fun nativeInit(
        reqArena: ByteBuffer,
        respRegion: ByteBuffer,
        wakeupPipeWriteFd: Int,
        hostCallbackObj: HostBridge,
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
    }
}
