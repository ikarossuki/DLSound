package com.github.anrimian.musicplayer.di.listening

import android.app.Application
import com.github.anrimian.musicplayer.core.library.ResolveResumePoint
import com.github.anrimian.musicplayer.data.listening.AppInformationRepository
import com.github.anrimian.musicplayer.data.listening.BackupRepository
import com.github.anrimian.musicplayer.data.listening.CatalogRepository
import com.github.anrimian.musicplayer.data.listening.LearningProgressRecorder
import com.github.anrimian.musicplayer.data.listening.LearningStore
import com.github.anrimian.musicplayer.data.listening.ListeningRepository
import com.github.anrimian.musicplayer.data.listening.PlayerSettingsStore
import com.github.anrimian.musicplayer.data.listening.SafLearningFiles
import com.github.anrimian.musicplayer.data.listening.VoiceRootAccess
import com.github.anrimian.musicplayer.di.Components
import com.github.anrimian.musicplayer.domain.interactors.player.ListeningQueue
import com.github.anrimian.musicplayer.domain.interactors.playlists.ListeningPlaylists
import com.github.anrimian.musicplayer.ui.learning.LearningViewModel
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers

/** The only integration point between the phone player and the upstream Dagger graph. */
internal class ListeningGraph(private val app: Application) {
    private val component = Components.getAppComponent()
    private val dao = component.compositionsDao()
    private val sources = component.storageSourceRepository()
    private val content = component.contentSourceHelper()

    val player = component.libraryPlayerInteractor()
    val externalPlayer by lazy { component.learningPlayerInteractor() }
    val coordinator = component.playerCoordinator()
    val timer = component.sleepTimerInteractor()
    private val playlists by lazy { component.playlistsInteractor() }
    val queue by lazy { ListeningQueue(player, coordinator, timer) }
    val lists by lazy { ListeningPlaylists(playlists) }
    val service by lazy { component.musicServiceInteractor() }
    val scanner by lazy { component.storageScannerInteractor() }

    val information by lazy { AppInformationRepository(app) }
    val settings = PlayerSettingsStore(app)
    val store = LearningStore(app)
    val roots by lazy { VoiceRootAccess(app, store) }
    val catalog by lazy { CatalogRepository(component.libraryRepository(), dao) }
    val listening = ListeningRepository(app, dao, sources, content)
    val resume = ResolveResumePoint(listening)

    val backups by lazy { BackupRepository(app, store, dao, playlists, sources, content, settings) }

    fun learning(libraryMode: Boolean = false, incoming: Boolean = false, folderSession: Boolean = false): LearningViewModel {
        if (!libraryMode) LearningProgressRecorder.start(app, externalPlayer, AndroidSchedulers.mainThread())
        return LearningViewModel(store, SafLearningFiles(app), listening::subtitleSource, externalPlayer,
            player, libraryMode, incoming, folderSession)
    }
}
