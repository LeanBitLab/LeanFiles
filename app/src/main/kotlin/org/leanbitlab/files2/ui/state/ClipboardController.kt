package org.leanbitlab.files2.ui.state

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.leanbitlab.files2.data.model.JobOpType
import org.leanbitlab.files2.host.FileBridge

class ClipboardController(
    private val bridge: FileBridge,
    private val scope: CoroutineScope,
    private val stateFlow: MutableStateFlow<DirUiState>,
    private val onReloadPath: (ByteArray) -> Unit,
    private val transferController: TransferController? = null,
    private val resolveVirtualPath: (Long) -> String? = { null },
) {
    fun copySelected() = stageClipboard(isCut = false)
    fun cutSelected() = stageClipboard(isCut = true)

    private fun stageClipboard(isCut: Boolean) {
        val snap = stateFlow.value.snapshot ?: return
        val sel = stateFlow.value.selectedIds
        val currentBytes = stateFlow.value.currentPathDisplay.encodeToByteArray()
        val slash = '/'.code.toByte()

        val rows = (0 until snap.count).filter { sel.contains(snap.id(it)) }
        val isCategory = stateFlow.value.isHomeCategory
        val items = rows.mapNotNull { row ->
            val nameBytes = snap.rawNameBytes(row)
            val fullBytes = if (isCategory) {
                resolveVirtualPath(snap.id(row))?.encodeToByteArray() ?: return@mapNotNull null
            } else if (currentBytes.isNotEmpty() && currentBytes.last() == slash) {
                currentBytes + nameBytes
            } else {
                currentBytes + byteArrayOf(slash) + nameBytes
            }
            Triple(snap.displayName(row), fullBytes, snap.size(row))
        }
        stateFlow.value = stateFlow.value.copy(
            selectedIds = emptySet(),
            clipboard = Clipboard(isCut = isCut, items = items.map { it.first to it.second }, itemSizes = items.map { it.third }),
            pendingExtract = null,
        )
    }

    fun cancelClipboard() {
        stateFlow.value = stateFlow.value.copy(clipboard = null)
    }

    fun pasteClipboard(currentPathBytes: ByteArray, childPathBytes: (ByteArray) -> ByteArray) {
        val clip = stateFlow.value.clipboard ?: return
        if (stateFlow.value.isVirtual) return
        stateFlow.value = stateFlow.value.copy(clipboard = null)
        val controller = transferController
        if (controller != null) {
            val opType = if (clip.isCut) JobOpType.MOVE else JobOpType.COPY
            val pairs = clip.items.map { (name, srcPath) ->
                val dstBytes = childPathBytes(name.encodeToByteArray())
                srcPath.decodeToString() to dstBytes.decodeToString()
            }
            val sizes = if (clip.itemSizes.isNotEmpty()) clip.itemSizes else clip.items.map { 0L }
            controller.enqueueTransfer(opType, pairs, sizes)
        } else {
            stateFlow.value = stateFlow.value.copy(isLoading = true)
            scope.launch {
                for ((name, srcPath) in clip.items) {
                    val dstBytes = childPathBytes(name.encodeToByteArray())
                    bridge.transfer(srcPath, dstBytes, if (clip.isCut) 1 else 0)
                }
                onReloadPath(currentPathBytes)
            }
        }
    }
}
