package com.abacatudo.receitas.core.media

import android.content.Context
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

sealed interface BarcodeScanOutcome {
    data class Success(val rawValue: String) : BarcodeScanOutcome
    data object Cancelled : BarcodeScanOutcome
    data class Unavailable(val messagePtBr: String) : BarcodeScanOutcome
}

/** Wrapper sobre Google Code Scanner sem necessidade de permissão ou preview CameraX. */
object BarcodeScannerLauncher {

    suspend fun scanBarcode(context: Context): BarcodeScanOutcome =
        suspendCancellableCoroutine { continuation ->
            val options = GmsBarcodeScannerOptions.Builder()
                .setBarcodeFormats(
                    Barcode.FORMAT_EAN_13,
                    Barcode.FORMAT_EAN_8,
                    Barcode.FORMAT_UPC_A,
                    Barcode.FORMAT_UPC_E,
                )
                .enableAutoZoom()
                .build()

            val scanner = runCatching {
                GmsBarcodeScanning.getClient(context, options)
            }.getOrElse {
                if (continuation.isActive) {
                    continuation.resume(
                        BarcodeScanOutcome.Unavailable(
                            "Leitor de código de barras indisponível neste aparelho. Digite o código manualmente ou fotografe o rótulo.",
                        ),
                    )
                }
                return@suspendCancellableCoroutine
            }

            scanner.startScan()
                .addOnSuccessListener { barcode ->
                    if (!continuation.isActive) return@addOnSuccessListener
                    val value = barcode.rawValue?.trim().orEmpty()
                    if (value.isNotEmpty()) {
                        continuation.resume(BarcodeScanOutcome.Success(value))
                    } else {
                        continuation.resume(BarcodeScanOutcome.Cancelled)
                    }
                }
                .addOnCanceledListener {
                    if (continuation.isActive) {
                        continuation.resume(BarcodeScanOutcome.Cancelled)
                    }
                }
                .addOnFailureListener {
                    if (continuation.isActive) {
                        continuation.resume(
                            BarcodeScanOutcome.Unavailable(
                                "Não foi possível iniciar o leitor de código de barras (Google Play Services indisponível). Digite o código manualmente.",
                            ),
                        )
                    }
                }
        }
}
