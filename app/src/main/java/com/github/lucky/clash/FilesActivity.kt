@file:Suppress("BlockingMethodInNonBlockingContext")

package com.github.lucky.clash

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.github.lucky.clash.common.util.grantPermissions
import com.github.lucky.clash.common.util.intent
import com.github.lucky.clash.common.util.ticker
import com.github.lucky.clash.common.util.uuid
import com.github.lucky.clash.design.FilesDesign
import com.github.lucky.clash.design.util.showExceptionToast
import com.github.lucky.clash.remote.FilesClient
import com.github.lucky.clash.service.model.Profile
import com.github.lucky.clash.util.fileName
import com.github.lucky.clash.util.withProfile
import kotlinx.coroutines.isActive
import kotlinx.coroutines.selects.select
import java.util.*
import java.util.concurrent.TimeUnit

class FilesActivity : BaseActivity<FilesDesign>() {
    override suspend fun main() {
        val uuid = intent.uuid ?: return finish()
        val profile = withProfile { queryByUUID(uuid) } ?: return finish()
        val root = uuid.toString()

        val design = FilesDesign(this)
        val client = FilesClient(this)
        val stack = Stack<String>()

        design.configurationEditable = profile.type != Profile.Type.Url
        design.fetch(client, stack, root)

        setContentDesign(design)

        val ticker = ticker(TimeUnit.MINUTES.toMillis(1))

        while (isActive) {
            select<Unit> {
                events.onReceive {
                    when (it) {
                        Event.ActivityStart -> {
                            design.fetch(client, stack, root)
                        }
                        else -> Unit
                    }
                }
                design.requests.onReceive {
                    // Refetch only when the visible listing may have changed
                    // and the request succeeded: navigation (PopStack /
                    // OpenDirectory) and mutations (delete / rename / import /
                    // export). Opening a file externally, failed requests,
                    // and ActivityStop (leaving the screen) leave the
                    // listing alone, so refetching there was pure I/O.
                    var refresh = false
                    try {
                        when (it) {
                            FilesDesign.Request.PopStack -> {
                                if (stack.empty()) {
                                    finish()
                                } else {
                                    stack.pop()
                                    refresh = true
                                }
                            }
                            is FilesDesign.Request.OpenDirectory -> {
                                stack.push(it.file.id)
                                refresh = true
                            }
                            is FilesDesign.Request.OpenFile -> {
                                val uri = client.buildDocumentUri(it.file.id)

                                val external = Intent(Intent.ACTION_VIEW)
                                    .setDataAndType(uri, "text/plain")
                                    .grantPermissions()

                                if (external.resolveActivity(packageManager) != null) {
                                    startActivityForResult(
                                        ActivityResultContracts.StartActivityForResult(),
                                        external
                                    )
                                } else {
                                    startActivity(FileViewerActivity::class.intent.setData(uri))
                                }
                            }
                            is FilesDesign.Request.DeleteFile -> {
                                client.deleteDocument(it.file.id)
                                refresh = true
                            }
                            is FilesDesign.Request.RenameFile -> {
                                val newName = design.requestFileName(it.file.name)

                                client.renameDocument(it.file.id, newName)
                                refresh = true
                            }
                            is FilesDesign.Request.ImportFile -> {
                                val uri: Uri? = startActivityForResult(
                                    ActivityResultContracts.GetContent(),
                                    "*/*"
                                )

                                if (uri != null) {
                                    if (it.file == null) {
                                        val name = design.requestFileName(uri.fileName ?: "File")

                                        client.importDocument(stack.last(), uri, name)
                                    } else {
                                        client.copyDocument(it.file!!.id, uri)
                                    }
                                    refresh = true
                                }
                            }
                            is FilesDesign.Request.ExportFile -> {
                                val uri: Uri? = startActivityForResult(
                                    ActivityResultContracts.CreateDocument("text/plain"),
                                    it.file.name
                                )

                                if (uri != null) {
                                    client.copyDocument(uri, it.file.id)
                                    refresh = true
                                }
                            }
                        }
                    } catch (e: Exception) {
                        design.showExceptionToast(e)
                        refresh = false
                    }

                    if (refresh) {
                        design.fetch(client, stack, root)
                    }
                }
                if (activityStarted) {
                    ticker.onReceive {
                        design.updateElapsed()
                    }
                }
            }
        }
    }

    override fun onBackPressed() {
        design?.requests?.trySend(FilesDesign.Request.PopStack)
    }

    private suspend fun FilesDesign.fetch(client: FilesClient, stack: Stack<String>, root: String) {
        val documentId = stack.lastOrNull() ?: root
        val files = if (stack.empty()) {
            val list = client.list(documentId)
            val config = list.firstOrNull { it.id.endsWith("config.yaml") }

            if (config == null || config.size > 0) list else listOf(config)
        } else {
            client.list(documentId)
        }

        swapFiles(files, stack.empty())
    }
}