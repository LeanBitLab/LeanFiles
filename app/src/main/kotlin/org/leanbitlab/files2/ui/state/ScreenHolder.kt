package org.leanbitlab.files2.ui.state

import android.app.Application
import android.os.Environment
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import org.leanbitlab.files2.data.db.LeanDatabaseHelper
import org.leanbitlab.files2.data.repo.ArchiveRepository
import org.leanbitlab.files2.data.repo.MetadataRepository
import org.leanbitlab.files2.host.BridgeHolder

/** Owns the screen model so an Activity recreation keeps the open folder, selection, viewers and transfers. */
class ScreenHolder(app: Application) : ViewModel() {
    private val db = LeanDatabaseHelper(app)
    val metadataRepo = MetadataRepository(db)
    val model = DirScreenModel(
        bridge = BridgeHolder.get(app),
        appFilesDir = app.filesDir,
        externalRootDir = Environment.getExternalStorageDirectory(),
        metaRepo = metadataRepo,
        volumeProvider = { VolumeDetector.detectVolumes(app) },
        archiveRepo = ArchiveRepository(BridgeHolder.get(app), app, app.contentResolver),
        context = app,
    )

    /** True once the first load has been requested; a recreated Activity must not reload. */
    var started = false

    override fun onCleared() {
        model.close()
        db.close()
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer { ScreenHolder(checkNotNull(this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY])) }
        }
    }
}
