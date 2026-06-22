// == Metadata ==
// @id local-music-demo
// @name 本地音乐
// @version 1.0.0
// @type MUSIC
// @author Echo User
// @description 播放本地存储的音乐文件
// == End Metadata ==

// ========== 配置 ==========
// 把你要播放的音乐文件路径填在这里
var playlist = [
  {
    id: "song_001",
    title: "示例歌曲1",
    artist: "歌手1",
    file: "/storage/emulated/0/Music/song1.mp3"
  },
  {
    id: "song_002",
    title: "示例歌曲2",
    artist: "歌手2",
    file: "/storage/emulated/0/Music/song2.mp3"
  }
];

// ========== 首页 ==========
function loadHomeFeed() {
  var items = playlist.map(function(s) {
    return {
      type: "track",
      id: s.id,
      title: s.title,
      artists: [{ id: "art_" + s.id, name: s.artist }],
      streamables: [{ id: s.file, quality: 0, type: "Server" }]
    };
  });

  return json.stringify({
    items: [{
      type: "tracks",
      id: "local_songs",
      title: "本地歌曲",
      items: items
    }]
  });
}

// ========== 歌曲详情 ==========
// trackObj 已解析为 JS 对象，包含 isDownload 字段
function loadTrack(trackObj) {
  return json.stringify(trackObj);
}

// ========== 获取播放地址 ==========
// streamableObj 已解析为 JS 对象，包含 isDownload 字段
function loadStreamableMedia(streamableObj) {
  return json.stringify({
    type: "server",
    sources: [{
      url: "file://" + streamableObj.id,
      quality: streamableObj.quality,
      type: "Progressive"
    }],
    merged: false
  });
}
