package com.officepro.android.ui.scanner

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import com.officepro.android.ui.files.FilesViewModel

private const val FAILED = "Scanner tidak bisa dibuka. Perlu Google Play Services, dan internet saat pertama kali dipakai."

@Composable
fun rememberScanner(vm: FilesViewModel): () -> Unit {
    val activity = LocalContext.current as Activity
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        if (it.resultCode == Activity.RESULT_OK) {
            vm.scan = GmsDocumentScanningResult.fromActivityResultIntent(it.data)
            if (vm.scan == null) vm.message = "Hasil scan tidak terbaca. Coba lagi."
        }
    }
    vm.scan?.let { result ->
        AlertDialog(
            onDismissRequest = {},
            title = { Text("Simpan hasil scan") },
            text = { Text("${result.pages?.size ?: 0} halaman. Pilih format.") },
            confirmButton = {
                TextButton(onClick = { vm.saveScan(asPdf = true) }) { Text("PDF") }
                TextButton(onClick = { vm.saveScan(asPdf = false) }) { Text("JPG") }
            },
            dismissButton = { TextButton(onClick = { vm.scan = null }) { Text("Buang") } }
        )
    }
    return {
        val options = GmsDocumentScannerOptions.Builder()
            .setGalleryImportAllowed(true)
            .setPageLimit(20)
            .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG, GmsDocumentScannerOptions.RESULT_FORMAT_PDF)
            .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
            .build()
        GmsDocumentScanning.getClient(options).getStartScanIntent(activity)
            .addOnSuccessListener { launcher.launch(IntentSenderRequest.Builder(it).build()) }
            .addOnFailureListener { vm.message = FAILED }
    }
}
