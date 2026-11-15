package org.leanbitlab.files2.ui.state

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.leanbitlab.files2.host.BridgeClient
import org.leanbitlab.files2.host.DirSnapshot

class ClipboardController(
    private val bridge: BridgeClient,
    private val scope: CoroutineScope,
    private val stateFlow: MutableStateFlow<DirUiState>,
    private val onReloadPath: (ByteArray) -> Unit,
) {
    fun copySelected() = stageClipboard(isCut = false)
    fun cutSelected() = stageClipboard(isCut = true)

    private fun stageClipboard(isCut: Boolean) {
        val snap = stateFlow.value.snapshot ?: return
        val sel = stateFlow.value.selectedIds
        val currentBytes = stateFlow.value.currentPathDisplay.encodeToByteArray()
        val slash = '/'.code.toByte()

        val items = (0 until snap.count).filter { sel.contains(snap.id(it)) }.map { row ->
            val nameBytes = snap.rawNameBytes(row)
            val fullBytes = if (currentBytes.isNotEmpty() && currentBytes.last() == slash) {
                currentBytes + nameBytes
            } else {
                currentBytes + byteArrayOf(slash) + nameBytes
            }
            snap.displayName(row) to fullBytes
        }
        stateFlow.value = stateFlow.value.copy(
            selectedIds = emptySet(),
            clipboard = Clipboard(isCut = isCut, items = items)
        )
    }

    fun cancelClipboard() {
        stateFlow.value = stateFlow.value.copy(clipboard = null)
    }

    fun pasteClipboard(currentPathBytes: ByteArray, childPathBytes: (ByteArray) -> ByteArray) {
        val clip = stateFlow.value.clipboard ?: return
        stateFlow.value = stateFlow.value.copy(clipboard = null, isLoading = true)
        scope.launch {
            for ((name, srcPath) in clip.items) {
                val dstBytes = childPathBytes(name.encodeToByteArray())
                bridge.transfer(srcPath, dstBytes, if (clip.isCut) 1 else 0)
            }
            onReloadPath(currentPathBytes)
        }
    }
}
