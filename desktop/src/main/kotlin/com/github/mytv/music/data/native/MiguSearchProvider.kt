package com.github.mytv.music.data.native

import com.github.mytv.music.data.ProviderInfo
import com.github.mytv.music.data.Song
import kotlinx.serialization.json.*
import java.net.URLEncoder
private const val MG_UA="Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/120.0 Safari/537.36"
private const val MG_ANDROID_UA="Android_migu/7.41.13 okhttp/3.12.13"
class MiguSearchProvider:BaseNativeProvider(ProviderInfo(id="migu",name="咪咕音乐",search=true,download=true,loginRequired=false)){
 private fun enc(v:String)=URLEncoder.encode(v,"UTF-8")
 override suspend fun searchSongs(cookie:String,keyword:String):List<Song>{
  val sw=enc("""{"song":1,"album":0,"singer":0,"tagSong":0,"mvSong":0,"songlist":0,"bestShow":1}""")
  val url="http://pd.musicapp.migu.cn/MIGUM2.0/v1.0/content/search_all.do?ua=Android_migu&version=5.0.1&text=${enc(keyword)}&pageNo=1&pageSize=30&searchSwitch=$sw"
  val root=NativeHttp.json.parseToJsonElement(NativeHttp.get(url,userAgent=MG_UA)).jsonObject
  return root["songResultData"]?.jsonObject?.get("result")?.jsonArray.orEmpty().mapNotNull{e->
   val x=e.jsonObject;fun s(k:String)=x[k]?.jsonPrimitive?.contentOrNull.orEmpty()
   val formats=(x["newRateFormats"]?:x["rateFormats"]?:x["audioFormats"]) as? JsonArray?:JsonArray(emptyList())
   val fmt=formats.maxByOrNull{f->when(f.jsonObject["formatType"]?.jsonPrimitive?.contentOrNull?.uppercase()){"ZQ","SQ","HQ"->4;"PQ"->3;"LQ"->1;else->0}}?.jsonObject
   val cid=s("contentId").ifBlank{s("id")};val name=s("name").ifBlank{s("songName")}
   if(cid.isBlank()||name.isBlank()||fmt==null)return@mapNotNull null
   val rt=fmt["resourceType"]?.jsonPrimitive?.contentOrNull.orEmpty().ifBlank{"2"}
   val artists=(x["singers"]?:x["artists"]?:x["singerList"]) as? JsonArray
   val artist=artists?.mapNotNull{it.jsonObject["name"]?.jsonPrimitive?.contentOrNull}?.joinToString(" / ").orEmpty().ifBlank{s("singer")}
   val album=(x["albums"] as? JsonArray)?.firstOrNull()?.jsonObject?.get("name")?.jsonPrimitive?.contentOrNull.orEmpty().ifBlank{s("album")}
   val img=(x["imgItems"] as? JsonArray)?.firstOrNull()?.jsonObject?.get("img")?.jsonPrimitive?.contentOrNull.orEmpty().ifBlank{s("img1")}
   Song(id="$cid|$rt",name=name,artist=artist,album=album,duration=s("duration").toIntOrNull()?:0,source="migu",cover=if(img.startsWith("//"))"https:$img" else img,link="https://music.migu.cn/v3/music/song/$cid",extra=mapOf("content_id" to cid,"resource_type" to rt,"copyright_id" to s("copyrightId"),"song_id" to s("songId"),"album_id" to s("albumId")))
  }
 }
 override suspend fun downloadUrl(cookie:String,song:Song,quality:AudioQuality):String{
  require(song.source=="migu"){"歌曲来源不是咪咕"}
  val cid=song.extra["content_id"].orEmpty().ifBlank{song.id.substringBefore("|")};val rt=song.extra["resource_type"].orEmpty().ifBlank{"2"}
  val tones=when(quality){AudioQuality.High->listOf("HQ");AudioQuality.Higher->listOf("SQ","HQ");AudioQuality.Standard,AudioQuality.Preview->listOf("PQ","LQ");else->listOf("ZQ","SQ","HQ","PQ","LQ")}
  for(tone in tones){
   val url="https://c.musicapp.migu.cn/MIGUM2.0/v2.1/content/listen-url?netType=01&resourceType=${enc(rt)}&contentId=${enc(cid)}&toneFlag=$tone"
   val root=runCatching{NativeHttp.json.parseToJsonElement(NativeHttp.get(url,headers=mapOf("Referer" to "https://music.migu.cn/"),cookie=cookie,userAgent=MG_ANDROID_UA)).jsonObject}.getOrNull()?:continue
   val stream=root["data"]?.jsonObject?.get("url")?.jsonPrimitive?.contentOrNull.orEmpty()
   if(stream.startsWith("http"))return stream
  }
  throw IllegalStateException("咪咕未返回完整播放地址，歌曲可能仅试听或无版权")
 }
}
