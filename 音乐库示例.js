// == Metadata ==
// @id yinyueku
// @name 音乐库
// @version 1.0.0
// @type MUSIC
// @author Echo User
// @description yinyueku.cn 在线音乐：搜索、榜单、播放
// == End Metadata ==

var API = "https://www.yinyueku.cn/api.php";

// 首页展示的榜单（取自站内 js/musicList.js 配置）
var LISTS = [
  { id: "music174722550994", source: "my", name: "飙升榜" },
  { id: "music174722510477", source: "my", name: "热歌榜" },
  { id: "music177182790223", source: "my", name: "新歌榜" },
  { id: "music174723163081", source: "my", name: "抖音热歌" },
  { id: "7785066739", source: "netease", name: "黑胶VIP热歌榜" }
];

function get(url) {
  return json.parse(http.get(url)); // 失败会抛出，由调用方 try/catch
}

// 站内条目 -> Echo Track；source/sign/pic_id/mid 存进 extras 供后续取封面/音源用
function toTrack(item) {
  var extras = {
    source: item.source || "netease",
    sign: item.sign || "",
    pic_id: String(item.pic_id || ""),
    mid: String(item.id)
  };
  var t = {
    id: extras.source + "_" + extras.mid,
    title: item.name || "Unknown",
    artists: (item.artist || []).map(function (a) {
      return { id: "art_" + a, name: a };
    }),
    streamables: [{
      id: String(item.id),
      quality: 0,
      type: "Server",
      extras: extras
    }],
    extras: extras
  };
  if (item.album) t.album = { id: "alb_" + item.album, title: item.album };
  return t;
}

// ========== 首页 ==========

function loadHomeFeed() {
  var shelves = [];
  for (var i = 0; i < LISTS.length; i++) {
    var l = LISTS[i];
    try {
      var data = get(API + "?types=playlist&id=" + encodeURIComponent(l.id) +
        "&source=" + l.source);
      if (!data || !data.length) continue;
      shelves.push({
        type: "tracks",
        id: "list_" + l.id,
        title: l.name,
        layout: "linear",
        items: data.slice(0, 20).map(toTrack)
      });
    } catch (e) {
      echo.log("榜单 " + l.name + " 加载失败: " + e.message);
    }
  }
  return json.stringify({ items: shelves });
}

// ========== 搜索 ==========

function loadSearchFeed(query) {
  var resp = get(API + "?types=search&search_meta=1&count=20&pages=1&name=" +
    encodeURIComponent(query));
  // 新版返回 {items:[...]，旧版直接是数组
  var items = (resp && resp.items) || (Array.isArray(resp) ? resp : []);
  if (!items.length) return json.stringify({ items: [] });
  return json.stringify({
    items: [{
      type: "tracks",
      id: "search",
      title: "搜索结果",
      items: items.map(toTrack)
    }]
  });
}

// ========== 播放前补全（取封面） ==========

function loadTrack(trackObj) {
  var ex = trackObj.extras || {};
  // Echo 的 trackToJsonObject 会丢掉 streamable 的 extras，这里补回去
  if (ex.source) {
    var ss = trackObj.streamables || [];
    for (var i = 0; i < ss.length; i++) ss[i].extras = ex;
  }
  if (!trackObj.cover && ex.pic_id) {
    try {
      var pic = get(API + "?types=pic&id=" + encodeURIComponent(ex.pic_id) +
        "&source=" + (ex.source || "netease") +
        "&song=" + encodeURIComponent(ex.mid || "") +
        "&sign=" + encodeURIComponent(ex.sign || ""));
      if (pic && pic.url) trackObj.cover = pic.url;
    } catch (e) {
      echo.log("封面获取失败: " + e.message);
    }
  }
  return json.stringify(trackObj);
}

// ========== 取音源 ==========

function loadStreamableMedia(streamableObj) {
  var ex = streamableObj.extras || {};
  var source = ex.source || "netease";
  var resp = get(API + "?types=url&id=" + encodeURIComponent(streamableObj.id) +
    "&source=" + source + "&sign=" + encodeURIComponent(ex.sign || ""));
  var url = (resp && resp.url) || "";
  // 与站内逻辑一致：网易云外链兜底 + CDN 域名修正
  if (!url && source === "netease") {
    url = "https://music.163.com/song/media/outer/url?id=" + streamableObj.id + ".mp3";
  }
  url = url.replace(/m7c\.music\./g, "m7.music.")
           .replace(/m8c\.music\./g, "m8.music.");
  return json.stringify({
    type: "server",
    sources: [{ url: url, quality: streamableObj.quality || 0, type: "Progressive" }],
    merged: false
  });
}
