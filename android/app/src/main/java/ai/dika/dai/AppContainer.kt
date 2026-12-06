package ai.dika.dai

import android.app.Application
import androidx.room.Room
import ai.dika.dai.agent.AgentController
import ai.dika.dai.data.MemoryRepository
import ai.dika.dai.data.ProviderRepository
import ai.dika.dai.data.TaskRepository
import ai.dika.dai.data.WorkflowRepository
import ai.dika.dai.data.db.DaiDatabase
import ai.dika.dai.data.prefs.SettingsStore
import ai.dika.dai.data.security.SecretStore
import ai.dika.dai.network.ModelService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Single wiring point; the app is small enough that manual injection is clearer than DI. */
class AppContainer(application: Application) {

    private val app = application.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val database: DaiDatabase = Room.databaseBuilder(app, DaiDatabase::class.java, DaiDatabase.NAME).build()

    val settings = SettingsStore(app)
    val providers = ProviderRepository(database, SecretStore(app))
    val tasks = TaskRepository(database)
    val memories = MemoryRepository(database)
    val workflows = WorkflowRepository(database)
    val models = ModelService()

    val agent: AgentController by lazy {
        AgentController(app, settings, providers, tasks, memories, workflows, models)
    }

    fun init() {
        scope.launch {
            runCatching { providers.seedDefaults() }
        }
    }
}
