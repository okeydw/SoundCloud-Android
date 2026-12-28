package com.scd.android

import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener

internal const val DOWNLOAD_SCHEME = "scd-download"

internal fun downloadUri(urn: String): Uri = Uri.fromParts(DOWNLOAD_SCHEME, urn, null)

@androidx.annotation.OptIn(UnstableApi::class)
class RoutingDataSource(
    private val localFactory: DataSource.Factory,
    private val networkFactory: DataSource.Factory,
) : DataSource {

    private val listeners = mutableListOf<TransferListener>()
    private var delegate: DataSource? = null

    override fun addTransferListener(transferListener: TransferListener) {
        listeners.add(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        val scheme = dataSpec.uri.scheme?.lowercase()
        val remote = scheme == "http" || scheme == "https"
        val source = if (remote) networkFactory.createDataSource() else localFactory.createDataSource()
        for (l in listeners) source.addTransferListener(l)
        delegate = source
        val request = if (scheme == DOWNLOAD_SCHEME) {
            val urn = dataSpec.uri.schemeSpecificPart
            val file = Downloads.localFile(urn) ?: throw java.io.FileNotFoundException(urn)
            dataSpec.withUri(Uri.fromFile(file))
        } else dataSpec
        return source.open(request)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
        delegate?.read(buffer, offset, length) ?: -1

    override fun getUri(): Uri? = delegate?.uri

    override fun getResponseHeaders(): Map<String, List<String>> =
        delegate?.responseHeaders ?: emptyMap()

    override fun close() {
        try {
            delegate?.close()
        } finally {
            delegate = null
        }
    }

    @androidx.annotation.OptIn(UnstableApi::class)
    class Factory(
        private val localFactory: DataSource.Factory,
        private val networkFactory: DataSource.Factory,
    ) : DataSource.Factory {
        override fun createDataSource(): DataSource = RoutingDataSource(localFactory, networkFactory)
    }
}
