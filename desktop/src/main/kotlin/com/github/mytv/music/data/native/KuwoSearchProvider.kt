package com.github.mytv.music.data.native
import com.github.mytv.music.data.ProviderInfo
import com.github.mytv.music.data.Song
import com.github.mytv.music.data.Playlist
import java.net.URLEncoder
import kotlinx.serialization.json.*
private const val KUWO_API="http://www.kuwo.cn/api/www/search/searchMusicBykeyWord"
private const val KUWO_UA="Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/120.0 Safari/537.36"
class KuwoSearchProvider:BaseNativeProvider(ProviderInfo(id="kuwo",name="酷我音乐",search=true,recommendedPlaylists=true,playlistSongs=true,loginRequired=false)) {

 override suspend fun recommendedPlaylists(cookie:String):List<Playlist> {
  val params=listOf("pn" to "0","rn" to "30","order" to "hot").joinToString("&"){(k,v)->"$k=$v"}
  val body=NativeHttp.get("http://wapi.kuwo.cn/api/pc/classify/playlist/getRcmPlayList?$params",cookie=cookie,randomIp=true,userAgent=KUWO_UA)
  val root=NativeHttp.json.parseToJsonElement(body).jsonObject
  val items=root["data"]?.jsonObject?.get("data")?.jsonArray.orEmpty()
  return items.mapNotNull { e ->
   val x=e.jsonObject
   fun s(k:String)=x[k]?.jsonPrimitive?.contentOrNull.orEmpty()
   val id=s("id");val name=s("name");if(id.isBlank()||name.isBlank())return@mapNotNull null
   val raw=s("img")
   Playlist(id=id,name=name,cover=if(raw.startsWith("http"))raw else if(raw.isBlank())"" else "http:$raw",trackCount=(s("songnum").ifBlank{s("total")}).toIntOrNull()?:0,playCount=s("listencnt").toLongOrNull()?:0,creator=s("uname"),description=s("desc"),source="kuwo",link="http://www.kuwo.cn/playlist_detail/$id")
  }
 }
 override suspend fun playlistSongs(cookie:String,id:String):List<Song> {
  val params=listOf("op" to "getlistinfo","pid" to id,"pn" to "0","rn" to "100","encode" to "utf8","keyset" to "pl2012","identity" to "kuwo","pcmp4" to "1","vipver" to "1","newver" to "1")
   .joinToString("&"){(k,v)->"${URLEncoder.encode(k,"UTF-8")}=${URLEncoder.encode(v,"UTF-8")}"}
  val body=NativeHttp.get("http://nplserver.kuwo.cn/pl.svc?$params",cookie=cookie,randomIp=true,userAgent=KUWO_UA)
  val root=NativeHttp.json.parseToJsonElement(body).jsonObject
  val items=root["musiclist"]?.jsonArray.orEmpty()
  val songs=items.mapNotNull { e ->
   val x=e.jsonObject
   fun s(k:String)=x[k]?.jsonPrimitive?.contentOrNull.orEmpty()
   val songId=s("id");val name=s("name").ifBlank{s("song_name")}
   if(songId.isBlank()||name.isBlank())return@mapNotNull null
   val raw=s("albumpic")
   val cover=when{raw.isBlank()->"";raw.startsWith("http")->raw;raw.startsWith("//")->"https:$raw";else->"http:$raw"}
   Song(id=songId,name=name,artist=s("artist").ifBlank{s("artist_name")},album=s("album"),duration=(s("duration").toDoubleOrNull()?.toInt()?:0),source="kuwo",cover=cover,link="http://www.kuwo.cn/play_detail/$songId",extra=mapOf("rid" to songId))
  }
  if(songs.isEmpty())error("酷我歌单没有返回曲目，歌单可能已失效或暂不可访问")
  return songs
 }

 override val supportsSearchPagination=true
 override suspend fun downloadUrl(cookie:String,song:Song,quality:AudioQuality):String {
  require(song.source=="kuwo") { "歌曲来源不是酷我" }
  val rid=song.extra["rid"]?.takeIf{it.isNotBlank()}?:song.id
  require(rid.isNotBlank()) { "酷我歌曲 ID 为空" }
  val candidates=if(quality==AudioQuality.Auto) listOf("320k","192k","128k") else when(quality) {
   AudioQuality.High -> listOf("320k")
   AudioQuality.Higher -> listOf("192k")
   AudioQuality.Standard,AudioQuality.Preview -> listOf("128k")
   else -> listOf("320k","192k","128k")
  }
  for(br in candidates) {
   val params=listOf("f" to "web","source" to "kwplayercar_ar_6.0.0.9_B_jiakong_vh.apk","from" to "PC","type" to "convert_url_with_sign","br" to br,"rid" to rid,"user" to "C_APK_guanwang_"+System.currentTimeMillis())
    .joinToString("&"){(a,b)->"${URLEncoder.encode(a,"UTF-8")}=${URLEncoder.encode(b,"UTF-8")}"}
   val raw=runCatching { NativeHttp.get("https://mobi.kuwo.cn/mobi.s?$params",cookie=cookie,randomIp=true,userAgent=KUWO_UA) }.getOrNull()?:continue
   val data=runCatching { NativeHttp.json.parseToJsonElement(raw).jsonObject["data"]?.jsonObject }.getOrNull()?:continue
   val url=data["url"]?.jsonPrimitive?.contentOrNull.orEmpty()
   if(url.startsWith("http")) return url
  }
  throw IllegalStateException("酷我暂时没有返回可播放地址，可能受版权或地区限制")
 }

 override suspend fun searchSongs(cookie:String,keyword:String):List<Song> = searchSongsPage(cookie,keyword,1,20).songs
 override suspend fun searchSongsPage(cookie:String,keyword:String,page:Int,limit:Int):SongSearchPage {
  val p=page.coerceAtLeast(1);val n=limit.coerceIn(1,50)
  val params=listOf("vipver" to "1","client" to "kt","ft" to "music","cluster" to "0","strategy" to "2012","encoding" to "utf8","rformat" to "json","mobi" to "1","issubtitle" to "1","show_copyright_off" to "1","pn" to (p-1).toString(),"rn" to n.toString(),"all" to keyword).joinToString("&"){(k,v)->"$k=${URLEncoder.encode(v,"UTF-8")}"}
  val body=NativeHttp.get("$KUWO_API?$params",cookie=cookie,randomIp=true,userAgent=KUWO_UA)
  val items=NativeHttp.json.parseToJsonElement(body).jsonObject["abslist"]?.jsonArray.orEmpty()
  val songs=items.mapNotNull { e ->
   val x=e.jsonObject
   fun s(k:String)=x[k]?.jsonPrimitive?.contentOrNull.orEmpty()
   val id=s("MUSICRID").removePrefix("MUSIC_");val name=s("SONGNAME")
   if(id.isBlank()||name.isBlank()||s("bitSwitch")=="0")return@mapNotNull null
   val duration=s("DURATION").toIntOrNull()?:0
   val info=s("MINFO");val match=Regex("""bitrate=(\d+).*?size=(\d+)""").findAll(info).maxByOrNull{it.groupValues[1].toIntOrNull()?:0}
   val raw=s("web_albumpic_short").ifBlank{s("hts_MVPIC")}
   val cover=when{raw.isBlank()->"";raw.startsWith("http")->raw;raw.startsWith("//")->"https:$raw";else->"https://img1.kuwo.cn$raw"}
   Song(id=id,name=name,artist=s("ARTIST"),album=s("ALBUM"),duration=duration,size=match?.groupValues?.getOrNull(2)?.toLongOrNull()?:0L,bitrate=match?.groupValues?.getOrNull(1)?.toIntOrNull()?:0,source="kuwo",cover=cover,link="https://www.kuwo.cn/play_detail/$id",extra=mapOf("rid" to id))
  }
  return SongSearchPage(songs,p,songs.size>=n)
 }
}