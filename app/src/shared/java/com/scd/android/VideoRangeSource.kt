package com.scd.android

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import java.io.EOFException

@OptIn(UnstableApi::class)
internal class VideoRangeSource(factory: DataSource.Factory, private val total: Long) : DataSource {
    private val http = factory.createDataSource()
    private var spec: DataSpec? = null
    private var position = 0L
    private var end = 0L
    private var remaining = 0L

    override fun addTransferListener(listener: TransferListener) = http.addTransferListener(listener)

    override fun open(dataSpec: DataSpec): Long {
        spec = dataSpec
        position = dataSpec.position
        if (position > total) throw EOFException("Seek past end of video")
        val available = total - position
        end = position + if (dataSpec.length == C.LENGTH_UNSET.toLong()) available else minOf(available, dataSpec.length)
        remaining = 0
        return end - position
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (position == end) return C.RESULT_END_OF_INPUT
        if (remaining == 0L) {
            http.close()
            val source = requireNotNull(spec)
            remaining = minOf(2L * 1024 * 1024, end - position)
            val uri = source.uri.buildUpon().appendQueryParameter("range", "$position-" + (position + remaining - 1)).build()
            val size = http.open(source.buildUpon().setUri(uri).setPosition(0L).setLength(C.LENGTH_UNSET.toLong()).build())
            if (size != C.LENGTH_UNSET.toLong() && size != remaining) throw EOFException("Unexpected video range")
        }
        val read = http.read(buffer, offset, minOf(remaining, length.toLong()).toInt())
        if (read < 0) throw EOFException("Incomplete video range")
        remaining -= read
        position += read
        return read
    }

    override fun getUri(): Uri? = spec?.uri

    override fun close() {
        spec = null
        remaining = 0
        http.close()
    }
}
