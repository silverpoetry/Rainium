package silverpoetry.rainium

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import silverpoetry.rainium.design.useTransparentSystemBars
import silverpoetry.rainium.feature.search.SearchModel
import silverpoetry.rainium.feature.search.SearchSettings
import silverpoetry.rainium.local.FileCatalog
import silverpoetry.rainium.local.FileEngineIcons

class SearchSettingsPreviewActivity : ComponentActivity() {
    private val model by viewModels<SearchModel> {
        viewModelFactory {
            initializer { SearchModel(FileCatalog(noBackupFilesDir), FileEngineIcons(noBackupFilesDir)) }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.useTransparentSystemBars()
        setRainiumContent { SearchSettings(model, ::finish) }
    }
}
