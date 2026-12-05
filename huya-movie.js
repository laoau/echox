// == Metadata ==
// @id huya-movie
// @name 虎牙电影直播
// @version 3.0.0
// @type MUSIC
// @author laoau
// @description 虎牙电影/直播 + IPTV 电影频道（走 metshop 中转 FLV 源），无需登录
// == End Metadata ==

// 频道表: [名称, 源地址, 封面]
// - metshop.top/huya/房间号：虎牙中转，自动算签名返回 FLV 流
// - 直连 .m3u8：地方台影视频道
var CHANNELS = [
  ["周星驰电影", "https://live.metshop.top/huya/11342412", "https://gitee.com/suxuang/logo/raw/master/mylogo/虎牙直播.png"],
  ["福宝儿丷", "https://live.metshop.top/huya/31059425", ""],
  ["伊太刀电影", "https://live.metshop.top/huya/31235261", ""],
  ["鯎爺", "https://live.metshop.top/huya/11352944", ""],
  ["薇薇ol", "https://live.metshop.top/huya/30712548", ""],
  ["东阳影视生活", "http://l.cztvcloud.com/channels/lantian/SXdongyang1/720p.m3u8", "https://www.xn--rgv465a.top/tvlogo/东阳影视生活.png"],
  ["倚天屠龙记", "https://live.metshop.top/huya/23734246", "https://gitee.com/suxuang/logo/raw/master/mylogo/埋堆堆.png"],
  ["刑事侦缉档案", "https://live.metshop.top/huya/29465856", "https://gitee.com/suxuang/logo/raw/master/mylogo/埋堆堆.png"],
  ["刘德华电影", "https://live.metshop.top/huya/11342424", "https://gitee.com/suxuang/logo/raw/master/mylogo/虎牙直播.png"],
  ["创世纪", "https://live.metshop.top/huya/29465852", "https://gitee.com/suxuang/logo/raw/master/mylogo/埋堆堆.png"],
  ["功夫电影", "https://live.metshop.top/huya/11352941", "https://gitee.com/suxuang/logo/raw/master/mylogo/虎牙直播.png"],
  ["南宁影视娱乐", "http://hls.nntv.cn/nnlive/YSYL_244.m3u8", "https://www.xn--rgv465a.top/tvlogo/南宁影视娱乐.png"],
  ["古天乐电影", "https://live.metshop.top/huya/29982675", "https://gitee.com/suxuang/logo/raw/master/mylogo/虎牙直播.png"],
  ["哈尔滨影视", "http://stream.hrbtv.net/yspd/sd/live.m3u8?zheild", "https://tb.zbds.top/logo/哈尔滨影视.png"],
  ["大唐双龙传", "https://live.metshop.top/huya/29465850", "https://gitee.com/suxuang/logo/raw/master/mylogo/埋堆堆.png"],
  ["大时代", "https://live.metshop.top/huya/23865161", "https://gitee.com/suxuang/logo/raw/master/mylogo/埋堆堆.png"],
  ["妙手仁心", "https://live.metshop.top/huya/29465853", "https://gitee.com/suxuang/logo/raw/master/mylogo/埋堆堆.png"],
  ["宇宙科幻合集", "https://live.metshop.top/huya/11342428", "https://gitee.com/suxuang/logo/raw/master/mylogo/虎牙直播.png"],
  ["寻秦记", "https://live.metshop.top/huya/30080146", "https://gitee.com/suxuang/logo/raw/master/mylogo/埋堆堆.png"],
  ["封神榜", "https://live.metshop.top/huya/29465849", "https://gitee.com/suxuang/logo/raw/master/mylogo/埋堆堆.png"],
  ["射雕英雄传", "https://live.metshop.top/huya/23824164", "https://gitee.com/suxuang/logo/raw/master/mylogo/埋堆堆.png"],
  ["强森电影", "https://live.metshop.top/huya/21059581", "https://gitee.com/suxuang/logo/raw/master/mylogo/虎牙直播.png"],
  ["怪兽电影", "https://live.metshop.top/huya/21059577", "https://gitee.com/suxuang/logo/raw/master/mylogo/虎牙直播.png"],
  ["成龙电影", "https://live.metshop.top/huya/11342386", "https://gitee.com/suxuang/logo/raw/master/mylogo/虎牙直播.png"],
  ["战争电影", "https://live.metshop.top/huya/21059574", "https://gitee.com/suxuang/logo/raw/master/mylogo/虎牙直播.png"],
  ["扫黄先锋", "https://live.metshop.top/huya/29465855", "https://gitee.com/suxuang/logo/raw/master/mylogo/埋堆堆.png"],
  ["无心法师", "https://live.metshop.top/huya/30080233", "https://gitee.com/suxuang/logo/raw/master/mylogo/埋堆堆.png"],
  ["末日电影合集", "https://live.metshop.top/yy/1354889019", "https://gitee.com/suxuang/logo/raw/master/mylogo/虎牙直播.png"],
  ["李连杰电影", "https://live.metshop.top/huya/11342390", "https://gitee.com/suxuang/logo/raw/master/mylogo/虎牙直播.png"],
  ["林正英电影", "https://live.metshop.top/huya/11342421", "https://gitee.com/suxuang/logo/raw/master/mylogo/虎牙直播.png"],
  ["枪战电影", "https://live.metshop.top/huya/21059579", "https://gitee.com/suxuang/logo/raw/master/mylogo/虎牙直播.png"],
  ["楚汉骄雄", "https://live.metshop.top/huya/29465854", "https://gitee.com/suxuang/logo/raw/master/mylogo/埋堆堆.png"],
  ["武侠电影", "https://live.metshop.top/huya/11342427", "https://gitee.com/suxuang/logo/raw/master/mylogo/虎牙直播.png"],
  ["沈腾电影", "https://live.metshop.top/huya/11601968", "https://gitee.com/suxuang/logo/raw/master/mylogo/虎牙直播.png"],
  ["法政先锋", "https://live.metshop.top/huya/23863804", "https://gitee.com/suxuang/logo/raw/master/mylogo/埋堆堆.png"],
  ["洗冤录", "https://live.metshop.top/huya/29465851", "https://gitee.com/suxuang/logo/raw/master/mylogo/埋堆堆.png"],
  ["活佛济公3", "https://live.metshop.top/huya/23903123", "https://gitee.com/suxuang/logo/raw/master/mylogo/埋堆堆.png"],
  ["浙江教科影视", "https://ali-m-l.cztv.com/channels/lantian/channel004/1080p.m3u8", "https://tb.zbds.top/logo/浙江教科影视.png"],
  ["狄仁杰电影", "https://live.metshop.top/huya/30080229", "https://gitee.com/suxuang/logo/raw/master/mylogo/虎牙直播.png"],
  ["玄幻电影", "https://live.metshop.top/huya/11342414", "https://gitee.com/suxuang/logo/raw/master/mylogo/虎牙直播.png"],
  ["王晶电影", "https://live.metshop.top/huya/11602058", "https://gitee.com/suxuang/logo/raw/master/mylogo/虎牙直播.png"],
  ["甄子丹电影", "https://live.metshop.top/huya/11352935", "https://gitee.com/suxuang/logo/raw/master/mylogo/虎牙直播.png"],
  ["电影丧尸片", "http://live.metshop.top/huya/21059578?cdn=alicdn", "https://gcore.jsdelivr.net/gh/yuanzl77/TVlogo@master/png/电影_丧尸片.png"],
  ["电影八点档", "http://live.metshop.top/huya/880261?cdn=alicdn", "https://gcore.jsdelivr.net/gh/yuanzl77/TVlogo@master/png/电影_八点档.png"],
  ["电影动作电影", "http://live.metshop.top/huya/11602077?cdn=alicdn", "https://gcore.jsdelivr.net/gh/yuanzl77/TVlogo@master/png/电影_动作电影.png"],
  ["电影周星星", "http://live.metshop.top/huya/11336587?cdn=alicdn", "https://gcore.jsdelivr.net/gh/yuanzl77/TVlogo@master/png/电影_周星星.png"],
  ["电影喜剧专场", "http://live.metshop.top/huya/11602044?cdn=alicdn", "https://gcore.jsdelivr.net/gh/yuanzl77/TVlogo@master/png/电影_喜剧专场.png"],
  ["电影嫣然影厅", "http://live.metshop.top/huya/11601977?cdn=alicdn", "https://gcore.jsdelivr.net/gh/yuanzl77/TVlogo@master/png/电影_嫣然影厅.png"],
  ["电影搞笑喜剧", "http://live.metshop.top/huya/11342423?cdn=alicdn", "https://gcore.jsdelivr.net/gh/yuanzl77/TVlogo@master/png/电影_搞笑喜剧.png"],
  ["电影梁家辉", "http://live.metshop.top/huya/11342429?cdn=alicdn", "https://gcore.jsdelivr.net/gh/yuanzl77/TVlogo@master/png/电影_梁家辉.png"],
  ["电影犯罪片", "http://live.metshop.top/huya/11352974?cdn=alicdn", "https://gcore.jsdelivr.net/gh/yuanzl77/TVlogo@master/png/电影_犯罪片.png"],
  ["电影蜘蛛侠", "http://live.metshop.top/huya/21059599?cdn=alicdn", "https://gcore.jsdelivr.net/gh/yuanzl77/TVlogo@master/png/电影_蜘蛛侠.png"],
  ["电影谍战", "http://live.metshop.top/huya/21059585?cdn=alicdn", "https://gcore.jsdelivr.net/gh/yuanzl77/TVlogo@master/png/电影_谍战.png"],
  ["电影谍战片", "http://live.metshop.top/huya/21059587?cdn=alicdn", "https://gcore.jsdelivr.net/gh/yuanzl77/TVlogo@master/png/电影_谍战片.png"],
  ["电影贺岁", "http://live.metshop.top/huya/11601971?cdn=alicdn", "https://gcore.jsdelivr.net/gh/yuanzl77/TVlogo@master/png/电影_贺岁.png"],
  ["电影高分动作", "http://live.metshop.top/huya/11352884?cdn=alicdn", "https://gcore.jsdelivr.net/gh/yuanzl77/TVlogo@master/png/电影_高分动作.png"],
  ["罪犯电影", "https://live.metshop.top/huya/11352962", "https://gitee.com/suxuang/logo/raw/master/mylogo/虎牙直播.png"],
  ["西游记2", "https://live.metshop.top/huya/29465859", "https://gitee.com/suxuang/logo/raw/master/mylogo/埋堆堆.png"],
  ["贺岁电影", "https://live.metshop.top/huya/11601986", "https://gitee.com/suxuang/logo/raw/master/mylogo/虎牙直播.png"],
  ["野蛮亲家", "https://live.metshop.top/huya/23863796", "https://gitee.com/suxuang/logo/raw/master/mylogo/埋堆堆.png"],
  ["金庸武侠", "https://live.metshop.top/huya/11342435", "https://gitee.com/suxuang/logo/raw/master/mylogo/虎牙直播.png"],
  ["金枝欲孽", "https://live.metshop.top/huya/29465847", "https://gitee.com/suxuang/logo/raw/master/mylogo/埋堆堆.png"],
  ["鉴证实录", "https://live.metshop.top/huya/23903183", "https://gitee.com/suxuang/logo/raw/master/mylogo/埋堆堆.png"],
  ["陀枪师姐", "https://live.metshop.top/huya/29465857", "https://gitee.com/suxuang/logo/raw/master/mylogo/埋堆堆.png"],
  ["鹿鼎记", "https://live.metshop.top/huya/23650774", "https://gitee.com/suxuang/logo/raw/master/mylogo/埋堆堆.png"],
  ["黄渤电影", "https://live.metshop.top/huya/11352876", "https://gitee.com/suxuang/logo/raw/master/mylogo/虎牙直播.png"],
];

var UA = "Mozilla/5.0 (Linux; Android 13; V2190A) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36";

// 判断源类型：m3u8 直连 or FLV 中转
function isM3u8(url) {
  return url.indexOf(".m3u8") >= 0 || url.indexOf("m3u8?") >= 0;
}

function toTrack(name, url, cover) {
  return {
    id: "iptv:" + name,
    title: name,
    artists: [{ id: "iptv", name: "直播源" }],
    cover: cover || "",
    type: "video",
    extras: { url: url },
    streamables: [{ id: url, quality: 0, type: "Server", extras: { url: url } }]
  };
}

function loadHomeFeed() {
  var items = [];
  for (var i = 0; i < CHANNELS.length; i++) {
    var c = CHANNELS[i];
    var t = toTrack(c[0], c[1], c[2]);
    t.type = "track";
    items.push(t);
  }
  return json.stringify({ items: items });
}

function loadTrack(trackObj) {
  var ex = trackObj.extras || {};
  if (trackObj.streamables) {
    for (var i = 0; i < trackObj.streamables.length; i++) {
      trackObj.streamables[i].extras = trackObj.extras || {};
    }
  }
  return json.stringify(trackObj);
}

function loadStreamableMedia(streamable) {
  var ex = streamable.extras || {};
  var url = ex.url || streamable.id;
  if (!url) return null;

  var isM3 = isM3u8(url);
  var type = isM3 ? "HLS" : "Progressive";

  echo.log("IPTV_URL " + url);
  return json.stringify({
    type: "server",
    sources: [{
      url: url,
      quality: 0,
      type: type,
      isLive: true,
      isVideo: true,
      title: isM3 ? "HLS" : "FLV",
      headers: { "User-Agent": UA }
    }],
    merged: false
  });
}

function loadSearchFeed(query) {
  var q = String(query || "").trim();
  var items = [];
  for (var i = 0; i < CHANNELS.length; i++) {
    var c = CHANNELS[i];
    if (c[0].indexOf(q) >= 0 || (c[1] && c[1].indexOf(q) >= 0)) {
      var t = toTrack(c[0], c[1], c[2]);
      t.type = "track";
      items.push(t);
    }
  }
  return json.stringify({ items: items });
}

function onInitialize() { echo.log("huya-movie v3 loaded, " + CHANNELS.length + " channels"); }
