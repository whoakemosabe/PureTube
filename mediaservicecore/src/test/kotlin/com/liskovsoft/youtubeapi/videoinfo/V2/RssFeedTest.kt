package com.liskovsoft.youtubeapi.videoinfo.V2
import org.junit.Assert.*
import org.junit.Test
class RssFeedTest {
    private fun xml(id:String,date:String)="""<feed xmlns="http://www.w3.org/2005/Atom" xmlns:yt="http://www.youtube.com/xml/schemas/2015"><entry><yt:videoId>$id</yt:videoId><title>Title</title><author><name>Ada</name></author><published>$date</published></entry></feed>"""
    @Test fun mergesAndSortsWithPartialFailures() {
        val http=object:HttpClient{override fun execute(request:HttpRequest):HttpReply=when(urlParameter(request.url,"channel_id")){
            "a"->HttpReply(200,xml("old","2026-01-01T00:00:00Z"))
            "b"->HttpReply(200,xml("new","2026-02-01T00:00:00Z"))
            else->HttpReply(503,"")
        }}
        val result=loadRssFeed(listOf("a","b","a","bad"),http).value!!
        assertEquals(listOf("new","old"),result.videos.map {it.videoId});assertEquals(setOf("bad"),result.failures.keys)
    }
    @Test fun rejectsMalformedXmlAndExternalEntities() {
        assertFalse(rssVideos("<feed>").ok)
        assertFalse(rssVideos("<html><body>blocked</body></html>").ok)
        assertFalse(rssVideos("<!DOCTYPE feed [<!ENTITY x SYSTEM 'file:///not-read'>]><feed>&x;</feed>").ok)
    }
    @Test fun channelShortsComeFromTheShortsPlaylistAndNoShortsIsNoFailure() {
        val channel="UC"+"a".repeat(22)
        assertEquals("UUSH"+"a".repeat(22),shortsPlaylistId(channel))
        assertNull(shortsPlaylistId("not a channel"))
        var asked:String?=null
        val found=loadChannelShortsFeed(channel,object:HttpClient{override fun execute(request:HttpRequest):HttpReply {
            asked=urlParameter(request.url,"playlist_id");return HttpReply(200,xml("s1","2026-01-01T00:00:00Z"))
        }})
        assertEquals("UUSH"+"a".repeat(22),asked)
        assertEquals(listOf("s1" to channel),found.value!!.map {it.videoId to it.channelId})
        assertEquals(emptyList<RssVideo>(),loadChannelShortsFeed(channel,object:HttpClient{override fun execute(request:HttpRequest)=HttpReply(404,"")}).value)
        assertFalse(loadChannelShortsFeed(channel,object:HttpClient{override fun execute(request:HttpRequest)=HttpReply(503,"")}).ok)
    }
}
