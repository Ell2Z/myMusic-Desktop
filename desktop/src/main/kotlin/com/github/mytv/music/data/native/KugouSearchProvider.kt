package com.github.mytv.music.data.native

import com.github.mytv.music.data.ProviderInfo
import com.github.mytv.music.data.Song
import kotlinx.serialization.json.*
import java.net.URLEncoder

private const val KG_UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/120.0 Safari/537.36"
class KugouSearchProvider : BaseNativeProvider(ProviderInfo(id="kugou",name="酷狗音乐",search=true,download=true,loginRequired=false)) {
 private fun enc(v:String)=URLEncoder.encode(v,"UTF-8")
 override suspend fun searchSongs(cookie:String,keyword:String):List<Song>{
  val url="https://songsearch.kugou.com/song_search_v2?keyword=${enc(keyword)}&platform=WebFilter&format=json&page=1&pagesize=30&userid=-1&clientver=&tag=em&filter=2&iscorrection=1&privilege_filter=0"
  val root=NativeHttp.json.parseToJsonElement(NativeHttp.get(url,cookie=cookie,randomIp=true,userAgent=KG_UA)).jsonObject
  return root["data"]?.jsonObject?.get("lists")?.jsonArray.orEmpty().mapNotNull{e->
   val x=e.jsonObject; fun s(k:String)=x[k]?.jsonPrimitive?.contentOrNull.orEmpty()
   val hash=listOf(s("FileHash"),s("HQFileHash"),s("SQFileHash"),s("ResFileHash")).firstOrNull{it.isNotBlank()}.orEmpty()
   val name=s("SongName"); if(hash.isBlank()||name.isBlank())return@mapNotNull null
   Song(id=hash,name=name,artist=s("SingerName"),album=s("AlbumName"),albumId=s("AlbumID"),duration=s("Duration").toIntOrNull()?:0,source="kugou",cover=s("Image").replace("{size}","240"),link="https://www.kugou.com/song/#hash=$hash",extra=mapOf("hash" to hash,"album_id" to s("AlbumID")))
  }
 }
 override suspend fun downloadUrl(cookie:String,song:Song,quality:AudioQuality):String{
  require(song.source=="kugou"){"歌曲来源不是酷狗"}
  val hash=song.extra["hash"].orEmpty().ifBlank{song.id}
  val url="https://wwwapi.kugou.com/yy/index.php?r=play/getdata&hash=${enc(hash)}&mid=1"
  val root=NativeHttp.json.parseToJsonElement(NativeHttp.get(url,headers=mapOf("Referer" to "https://www.kugou.com/"),cookie=cookie,randomIp=true,userAgent=KG_UA)).jsonObject
  val data=root["data"]?.jsonObject?:error("酷狗未返回播放信息")
  return listOf("play_url","play_backup_url").firstNotNullOfOrNull{data[it]?.jsonPrimitive?.contentOrNull?.takeIf{u->u.startsWith("http")}}
   ?:throw IllegalStateException("酷狗暂未提供可播放地址（可能受版权限制）")
 }
}
