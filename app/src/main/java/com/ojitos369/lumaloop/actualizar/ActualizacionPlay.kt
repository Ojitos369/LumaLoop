package com.ojitos369.lumaloop.actualizar

import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.UpdateAvailability

/**
 * Aviso de actualización de Google Play (In-App Updates, flujo inmediato) para la variante «play»: si Play tiene una
 * versión más nueva, muestra su pantalla oficial de «Actualización disponible». Si el usuario la cierra, la app sigue.
 * Crear en la inicialización de la actividad (registra un ActivityResultLauncher, que debe existir antes de STARTED).
 */
class ActualizacionPlay(private val actividad: ComponentActivity) {
    // Perezoso: se construye antes de onCreate, cuando la actividad aún no tiene contexto (create() lo pide y truena).
    private val gestor by lazy { AppUpdateManagerFactory.create(actividad) }
    private val lanzador: ActivityResultLauncher<IntentSenderRequest> =
        actividad.registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { }

    /** Al abrir la app: avisa si hay versión nueva en Play. */
    fun revisar() = lanzarSi { it == UpdateAvailability.UPDATE_AVAILABLE }

    /** Al volver a la app: retoma una actualización inmediata que quedó a medias (requisito de Play). */
    fun retomar() = lanzarSi { it == UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS }

    private fun lanzarSi(condicion: (Int) -> Boolean) {
        gestor.appUpdateInfo.addOnSuccessListener { info ->
            if (condicion(info.updateAvailability()) && info.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE)) {
                runCatching { gestor.startUpdateFlowForResult(info, lanzador, AppUpdateOptions.newBuilder(AppUpdateType.IMMEDIATE).build()) }
            }
        }
        // Sin Play Store o instalada fuera de Play: no hay nada que avisar.
    }
}
