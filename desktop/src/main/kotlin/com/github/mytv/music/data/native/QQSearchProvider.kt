package com.github.mytv.music.data.native
import com.github.mytv.music.data.ProviderInfo
import com.github.mytv.music.data.Song
import kotlinx.serialization.json.*
import java.util.UUID
private const val QQ_API="https://u.y.qq.com/cgi-bin/musicu.fcg"
private const val QQ_MODULE="music.search.SearchCgiService"
private const val QQ_METHOD="DoSearchForQQMusicDesktop"
private const val QQ_COVER="https://y.gtimg.cn/music/photo_new/T002R300x300M000"
private const val QQ_UA="Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36"
class QQSearchProvider: BaseNativeProvider(ProviderInfo(id="qq",name="QQ音乐",search=true,loginRequired=false)) {
 override val supportsSearchPagination=true
 override suspend fun searchSongs(cookie:String,keyword:String):List<Song> = searchSongsPage(cookie,keyword,1,20).songs
 override suspend fun searchSongsPage(cookie:String,keyword:String,page:Int,limit:Int):SongSearchPage {
  val p=page.coerceAtLeast(1); val n=limit.coerceIn(1,50)
  val payload=buildJsonObject {
   putJsonObject("comm") {
    put("_channelid","0");put("_os_version","6.2.9200-2");put("ct","19");put("cv","2151")
    put("guid","1F70E520B2EAA7D25E11760783C53CA9");put("patch","118");put("psrf_access_token_expiresAt",0)
    put("psrf_qqaccess_token","");put("psrf_qqopenid","");put("psrf_qqunionid","");put("tmeAppID","qqmusic")
    put("tmeLoginType",0);put("uin","0");put("wid","7223299733393904640");put("inCharset","utf-8");put("outCharset","utf-8")
   }
   putJsonObject(QQ_MODULE) {
    put("module",QQ_MODULE);put("method",QQ_METHOD)
    putJsonObject("param") { put("grp",1);put("num_per_page",n);put("page_num",p);put("query",keyword);put("search_type",0);put("remoteplace","txt.newclient.top");put("searchid",UUID.randomUUID().toString().replace("-","").uppercase()+"00001") }
   }
  }
  val body=NativeHttp.postJson(QQ_API,payload.toString(),headers=mapOf("Referer" to "https://y.qq.com/","Accept" to "application/json"),randomIp=true,userAgent=QQ_UA).body
  val root=NativeHttp.json.parseToJsonElement(body).jsonObject
  val node=root[QQ_MODULE]?.jsonObject?:error("QQ音乐搜索响应缺少节点")
  val code=node["code"]?.jsonPrimitive?.intOrNull?:0
  if(code!=0) error("QQ音乐搜索接口错误：$code")
  val items=node["data"]?.jsonObject?.get("body")?.jsonObject?.get("song")?.jsonObject?.get("list")?.jsonArray.orEmpty()
  val songs=items.mapNotNull { e ->
   val x=e.jsonObject
   fun s(o:JsonObject,k:String)=o[k]?.jsonPrimitive?.contentOrNull.orEmpty()
   fun l(o:JsonObject,k:String)=o[k]?.jsonPrimitive?.longOrNull?:0L
   val album=x["album"]?.jsonObject?:JsonObject(emptyMap());val file=x["file"]?.jsonObject?:JsonObject(emptyMap())
   val mid=s(x,"songmid").ifBlank{ s(x,"mid") };val name=s(x,"songname").ifBlank{s(x,"title")}.ifBlank{s(x,"name")}
   if(mid.isBlank()||name.isBlank()) return@mapNotNull null
   val artists=x["singer"]?.jsonArray.orEmpty().mapNotNull{it.jsonObject["name"]?.jsonPrimitive?.contentOrNull}
   val sec=x["interval"]?.jsonPrimitive?.intOrNull?:0
   val flac=l(file,"size_flac");val mp3=l(file,"size_320mp3");val low=l(file,"size_128mp3")
   val size=if(flac>0)flac else if(mp3>0)mp3 else low
   val br=if(flac>0&&sec>0)(flac*8/1000/sec).toInt() else if(mp3>0)320 else if(low>0)128 else 0
   val albumMid=s(x,"albummid").ifBlank{s(album,"mid")}
   Song(id=mid,name=name,artist=artists.joinToString("、"),album=s(x,"albumname").ifBlank{s(album,"name")}.ifBlank{s(album,"title")},duration=sec,size=size,bitrate=br,source="qq",cover=if(albumMid.isBlank())"" else "$QQ_COVER$albumMid.jpg",link="https://y.qq.com/n/ryqq/songDetail/$mid",extra=mapOf("songmid" to mid))
  }
  return SongSearchPage(songs,p,songs.size>=n)
 }
}