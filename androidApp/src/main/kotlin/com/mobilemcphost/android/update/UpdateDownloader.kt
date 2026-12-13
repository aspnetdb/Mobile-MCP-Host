package com.mobilemcphost.android.update

import android.app.DownloadManager
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Environment
import androidx.core.content.FileProvider
import kotlinx.coroutines.delay
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.ZipInputStream

/**
 * Handles downloading ZIP updates and extracting APK for installation.
 * Uses Android DownloadManager for background downloads.
 */
class UpdateDownloader(private val context: Context) {

    private val downloadManager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager

    /**
     * Download a ZIP file, extract the APK, and return the APK file.
     * @param url The ZIP download URL
     * @param onProgress Progress callback (0-100)
     * @return The extracted APK file, or null if failed
     */
    suspend fun downloadAndExtractApk(
        url: String,
        onProgress: (Int) -> Unit = {}
    ): File? {
        return try {
            // Start download
            val request = DownloadManager.Request(Uri.parse(url)).apply {
                setTitle("Mobile MCP Host Update")
                setDescription("Downloading update...")
                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
                setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, "update.zip")
            }

            val downloadId = downloadManager.enqueue(request)

            // Wait for download to complete
            var downloaded = false
            var apkFile: File? = null

            while (!downloaded) {
                val query = DownloadManager.Query().setFilterById(downloadId)
                val cursor: Cursor? = downloadManager.query(query)

                if (cursor != null && cursor.moveToFirst()) {
                    val statusIndex = cursor.getColumnIndex(DownloadManager.COLUMN_STATUS)
                    val status = cursor.getInt(statusIndex)

                    when (status) {
                        DownloadManager.STATUS_SUCCESSFUL -> {
                            downloaded = true
                            val localUri = cursor.getString(
                                cursor.getColumnIndex(DownloadManager.COLUMN_LOCAL_URI)
                            )
                            val zipFile = File(Uri.parse(localUri).path ?: "")
                            apkFile = extractApkFromZip(zipFile)
                        }
                        DownloadManager.STATUS_FAILED -> {
                            downloaded = true
                            apkFile = null
                        }
                        DownloadManager.STATUS_RUNNING -> {
                            val bytesDownloaded = cursor.getLong(
                                cursor.getColumnIndex(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
                            )
                            val bytesTotal = cursor.getLong(
                                cursor.getColumnIndex(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
                            )
                            if (bytesTotal > 0) {
                                onProgress((bytesDownloaded * 100 / bytesTotal).toInt())
                            }
                        }
                    }
                    cursor.close()
                }

                if (!downloaded) {
                    delay(500)
                }
            }

            apkFile
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    /**
     * Extract the first APK file from a ZIP archive.
     */
    private fun extractApkFromZip(zipFile: File): File? {
        return try {
            val outputDir = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "extracted")
            outputDir.mkdirs()

            ZipInputStream(FileInputStream(zipFile)).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory && entry.name.endsWith(".apk")) {
                        val apkFile = File(outputDir, entry.name)
                        FileOutputStream(apkFile).use { fos ->
                            zis.copyTo(fos)
                        }
                        zis.closeEntry()
                        // Clean up ZIP file
                        zipFile.delete()
                        return apkFile
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
            null
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    /**
     * Install an APK file using the system package installer.
     */
    fun installApk(apkFile: File) {
        val apkUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )

        val intent = android.content.Intent(android.content.Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, "application/vnd.android.package-archive")
            flags = android.content.Intent.FLAG_ACTIVITY_NEW_TASK or
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
        }

        context.startActivity(intent)
    }
}
