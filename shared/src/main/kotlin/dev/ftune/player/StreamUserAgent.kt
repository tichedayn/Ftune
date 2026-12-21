package dev.ftune.player

import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper

/**
 * User-Agent для скачивания аудиопотока. NewPipeExtractor получает ссылки как клиент visionOS
 * (в адресе c=VISIONOS), и googlevideo отвечает на них HTTP 403, если качать с другим User-Agent.
 */
fun streamUserAgent(url: String, default: String): String =
    if ("c=VISIONOS" in url || "/c/VISIONOS/" in url) YoutubeParsingHelper.getVisionOsUserAgent(null)
    else default
