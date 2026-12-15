package com.nattv.app.domain.model

data class XmlTvChannel(
    val id: String,
    val displayName: String,
    val iconUrl: String? = null
)

data class XmlTvProgramme(
    val channelId: String,
    val title: String,
    val description: String? = null,
    val startUtcMillis: Long,
    val endUtcMillis: Long
)

data class XmlTvGuide(
    val channels: List<XmlTvChannel>,
    val programmes: List<XmlTvProgramme>
)
