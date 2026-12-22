# myMusic Desktop 音源脚本

桌面版音源脚本使用 JavaScript（.js），每个脚本是一个独立文件。默认目录：

`%USERPROFILE%\\.mymusic\\sources`

可在播放器左侧「音源管理」中导入、编辑、验证、保存、导出和删除脚本。保存后会重新加载音源；无需重新编译播放器。

## 最小接口

脚本通过 `module.exports` 导出对象：

```javascript
module.exports = {
  id: "example",
  name: "示例音源",
  search: true,
  download: true,
  searchPlaylist: false,
  recommendedPlaylists: false,
  playlistSongs: false,

  searchSongs(keyword, cookie) {
    // 返回标准 Song 数组
    return [{
      id: "track-id",
      name: "歌曲名称",
      artist: "歌手",
      album: "专辑",
      source: "example",
      duration: 240
    }];
  },

  downloadUrl(song, quality, cookie) {
    // quality: auto / low / standard / higher / high / lossless / hires ...
    return "https://media.example.com/audio.mp3";
  }
};
```

## 可选方法

- `searchPlaylists(keyword, cookie)`：返回标准 Playlist 数组。
- `recommendedPlaylists(cookie)`：返回推荐 Playlist 数组。
- `playlistSongs(playlistId, cookie)`：返回标准 Song 数组。

Song 字段包括 `id`、`name`、`artist`、`album`、`duration`、`source`、`url`、`ext`、`cover`、`link`、`extra`、`is_vip`。Playlist 字段包括 `id`、`name`、`cover`、`track_count`、`play_count`、`creator`、`description`、`source`、`link`。

## 网络请求

运行环境提供 `api.request(method, url, headersJson, body)`，返回响应正文字符串。平台传入的 cookie 会作为各方法的最后一个参数提供；脚本可按目标站点要求自行写入 Cookie 请求头。例如：

```javascript
const body = api.request(
  "GET",
  "https://example.com/api/search?q=" + encodeURIComponent(keyword),
  JSON.stringify({ "User-Agent": "Mozilla/5.0" }),
  ""
);
const response = JSON.parse(body);
```

POST 请求示例：

```javascript
const body = api.request(
  "POST",
  "https://example.com/api",
  JSON.stringify({ "Content-Type": "application/json" }),
  JSON.stringify({ keyword: "hello" })
);
```

请求有连接、读取和总时限。脚本运行环境不提供 Java 包、反射、文件系统或进程 API；脚本仍可向网络发送请求，请只导入可信来源的脚本。

## 当前阶段限制

目前首版脚本接口覆盖搜索、播放地址和歌单基础能力；账号登录、Cookie 管理、歌词、排行榜、音质档位探测、加密流解密等高级接口尚未开放。脚本方法为同步 JavaScript 函数，不要使用 async/await。汽水音乐的签名、加密播放流和登录能力需要专门适配，不能仅靠普通 URL 请求实现。
