package io.github.frigatecompanion.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import coil3.compose.AsyncImage
import io.github.frigatecompanion.Languages
import io.github.frigatecompanion.R
import io.github.frigatecompanion.container
import io.github.frigatecompanion.data.Camera
import io.github.frigatecompanion.ui.theme.CompanionTheme
import kotlinx.coroutines.launch

/** Escolha da câmera ao colocar (ou reconfigurar) o widget na tela inicial. */
class CameraWidgetConfigActivity : ComponentActivity() {

    private var widgetId = AppWidgetManager.INVALID_APPWIDGET_ID

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(Languages.wrap(newBase))
    }

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        widgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        // Voltar sem escolher cancela a criação do widget.
        setResult(RESULT_CANCELED, resultIntent())
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }
        setContent {
            CompanionTheme {
                val cameras by container.cameras.state.collectAsStateWithLifecycle()
                var loading by remember { mutableStateOf(true) }
                LaunchedEffect(Unit) {
                    if (container.cameras.state.value.isEmpty()) container.cameras.refresh()
                    loading = false
                }
                Scaffold(
                    topBar = {
                        TopAppBar(
                            title = { Text(stringResource(R.string.widget_pick_camera)) },
                            navigationIcon = {
                                IconButton(onClick = ::finish) {
                                    Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.cancel))
                                }
                            },
                        )
                    },
                ) { padding ->
                    when {
                        cameras.isEmpty() && loading -> Box(Modifier.fillMaxSize().padding(padding), Alignment.Center) {
                            CircularProgressIndicator()
                        }
                        cameras.isEmpty() -> Box(Modifier.fillMaxSize().padding(padding).padding(24.dp), Alignment.Center) {
                            Text(stringResource(R.string.widget_no_cameras), style = MaterialTheme.typography.bodyLarge)
                        }
                        else -> LazyColumn(
                            modifier = Modifier.fillMaxSize().padding(top = padding.calculateTopPadding()),
                            contentPadding = WindowInsets.navigationBars.asPaddingValues(),
                        ) {
                            items(cameras, key = { it.name }) { camera -> CameraRow(camera) { choose(camera) } }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun CameraRow(camera: Camera, onClick: () -> Unit) {
        val url = remember(camera.name) { container.api.latestImageUrl(camera.name, 120) }
        ListItem(
            headlineContent = { Text(camera.displayName) },
            leadingContent = {
                AsyncImage(
                    model = url,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(width = 72.dp, height = 40.dp).clip(MaterialTheme.shapes.small),
                )
            },
            modifier = Modifier.clickable(onClick = onClick),
        )
    }

    private fun choose(camera: Camera) {
        WidgetPrefs.set(this, widgetId, camera.name, camera.displayName)
        lifecycleScope.launch {
            setResult(RESULT_OK, resultIntent())
            finish()
            // A primeira imagem chega logo depois (o widget já aparece com o nome).
            applicationContext.container.scope.launch { CameraWidgetProvider.render(applicationContext, widgetId) }
        }
    }

    private fun resultIntent() = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
}
