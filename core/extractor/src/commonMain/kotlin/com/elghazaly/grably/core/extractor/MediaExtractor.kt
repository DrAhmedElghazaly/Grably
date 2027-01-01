package com.elghazaly.grably.core.extractor

import com.elghazaly.grably.core.model.ChannelDetails
import com.elghazaly.grably.core.model.Comment
import com.elghazaly.grably.core.model.ItemKind
import com.elghazaly.grably.core.model.MediaItem
import com.elghazaly.grably.core.model.MediaSection
import com.elghazaly.grably.core.model.Page
import com.elghazaly.grably.core.model.PlaylistDetails
import com.elghazaly.grably.core.model.SearchFilter
import com.elghazaly.grably.core.model.VideoDetails

/** Platform-agnostic contract for online media lookups (search, feeds, stream info). */
interface MediaExtractor {
    fun canHandle(url: String): Boolean
    fun linkKind(url: String): ItemKind?
    suspend fun suggestions(query: String): List<String>
    suspend fun search(query: String, filter: SearchFilter, page: Any? = null): Page<MediaItem>
    suspend fun trending(page: Any? = null): Page<MediaItem>
    suspend fun musicHome(): List<MediaSection>
    suspend fun details(url: String): VideoDetails
    suspend fun comments(url: String, page: Any? = null): Page<Comment>
    suspend fun channel(url: String, page: Any? = null): ChannelDetails
    suspend fun channelTab(url: String, tab: com.elghazaly.grably.core.model.ChannelTab, page: Any? = null): Page<MediaItem>
    suspend fun playlist(url: String, page: Any? = null): PlaylistDetails
}
