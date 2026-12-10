<div align="center">

# freetube

<img src="docs/icon.png" width="180" alt="freetube icon" />

### Free, open-source YouTube alternative for Android
### بديل يوتيوب مجاني ومفتوح المصدر لأندرويد

**Watch YouTube without ads · Background play · Fast video & audio downloads · Shorts · Live streams · YouTube Music · Android TV**

**يوتيوب بدون إعلانات · تشغيل في الخلفية · تحميل فيديو وصوت بسرعة · شورتس · بث مباشر · يوتيوب ميوزك · Android TV**

[![Android](https://img.shields.io/badge/Android-7.0%2B-3DDC84?style=flat-square&logo=android&logoColor=white)](#download)
[![Media3 ExoPlayer](https://img.shields.io/badge/Player-Media3%20ExoPlayer-E50914?style=flat-square)](#english)
[![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?style=flat-square&logo=kotlin&logoColor=white)](#english)
[![License: GPL-3.0](https://img.shields.io/badge/License-GPLv3-blue.svg?style=flat-square)](LICENSE)

## [تحميل freetube v2.6.6 لأندرويد · Download the Android APK](https://github.com/ali-zahafa/freetube/releases/download/v2.6.6/freetube-v2.6.6.apk)

**لمستخدمي v2.6.0 Preview:** النسخة الرسمية تُثبّت كتطبيق منفصل ببيانات مستقلة. يمكنك الاحتفاظ بالنسخة التجريبية للوصول إلى سجلّها.

**Coming from v2.6.0 Preview?** The official app installs separately and has its own data. Keep the preview installed if you want access to its history.

إذا طلب Google Play Protect فحص التطبيق، اختر **Scan app** واتبع النتيجة على جهازك. الصورة من فحص النسخة التجريبية على هاتف أحد المستخدمين.

If Google Play Protect offers a scan, choose **Scan app** and follow the result on your device. The screenshot shows a user's scan of the preview build.

<img src="docs/screenshots/play-protect-preview.jpg" width="280" alt="Google Play Protect scan result on a user's phone / نتيجة فحص النسخة التجريبية على هاتف مستخدم" />

[English](#english) · [العربية](#arabic)

</div>

---

<a id="english"></a>

## English

**freetube** is a free, open-source **YouTube alternative** and streaming app for Android. Watch YouTube videos, Shorts and live streams **without ads**, keep listening **in the background** with the screen off, and **download** videos and audio at full speed — no Google account required. It also works as a lightweight **YouTube Music** player and runs on phones, tablets and **Android TV**.

Home and Shorts suggest videos based on your recent searches and watch history. Channels you watch more often or more fully get more weight. With an empty history, both feeds show general suggestions. Personalization is free and works when signed out.

Built with Kotlin, Jetpack Compose and AndroidX Media3 (ExoPlayer).

### What's new in freetube 2.6.6

Copy a public Facebook video or Reel link and return to FreeTube to download it. If a file is unavailable, open the Facebook page inside the app. Copy a Spotify track link to download matching YouTube audio at the best available original quality. When the recording is uncertain, choose a result. The download comes from YouTube.

### What's new in freetube 2.6.4

- Improved recovery from rejected or expired YouTube stream URLs (HTTP 403). When Innertube provides the required format metadata, fallback audio/video streams now use NewPipe-generated segmented DASH sources instead of relying only on a raw progressive request. The app refreshes stream extraction and retries supported routes before showing a playback error.

### What's new in freetube 2.6.2

A thin watch progress bar now appears on search results and suggested video thumbnails for up to 90 days.

Tap the picture-in-picture window, then tap the headphones to close the floating video and continue listening in the background.

### What's new in freetube 2.6.1

- Choose **Video** or **Audio** in the download sheet to see the available qualities for each.
- To save a clip, choose a quality, select **Cut**, and enter the start and end times in minutes and seconds. This works for both video and audio.
- Downloads and clips can use up to 16 parallel range requests on supported servers, with one progress bar.
- Audio quality settings now include **Auto**, **High**, and **Data Saver**. When the source offers multiple audio encodings for your language, audio quality can be selected independently of video resolution.

### What's new in freetube 2.6.0

- Play videos with ExoPlayer or switch to the web player. Continue listening with the screen off. From the media notification, go to the previous or next video, or seek back or forward by 10 seconds.
- Read the original captions alongside an Arabic translation. Open a copied YouTube link in the app and return to videos from your watch history.
- Find the newest videos and live streams first on channel pages. Swipe through multiple pages of a channel’s Shorts.
- Save video and audio for offline playback. SponsorBlock can skip marked segments, and DeArrow can show community-provided titles and thumbnails where available.

### ✨ Features

#### ▶️ Playback
- **Ad-free YouTube** and YouTube Music streaming, up to **4K and HDR** on supported devices, with a fixed-quality lock
- **Background playback** with an ON/OFF setting — keep listening with the screen locked or while using other apps
- **"Play in background" button** on videos *and* Shorts: switches to audio only and goes straight to the home screen — no floating window
- **Media notification that stays while paused**, with a **✕ close button** that stops playback and exits the app
- **Lock-screen, Bluetooth and headset controls** (Media3 `MediaSession`)
- **Smart audio focus**: pauses for phone calls, lowers volume for navigation prompts, never resumes on its own after you pause; pauses when headphones or Bluetooth disconnect
- **Auto-recovery** after a dropped connection or an expired stream link, from the same position
- **Optimised player**: hardware-decoder-aware codec choice (AV1 / VP9 / H.264), decoder fallback, smooth adaptive quality, fewer rebuffering stalls
- **Live streams** with real quality switching between the qualities the stream offers
- Picture-in-Picture, playback speed, subtitles / captions, audio-track languages, video gestures, **SponsorBlock**
- Two mini-player styles and a Liquid Glass design

#### ⬇️ Downloads
- **YouTube video downloader**: up to 4K / HDR (MP4 or WebM), with exact (or clearly estimated) file sizes and real codec names
- **YouTube audio downloader**: choose the audio quality — the original **M4A (AAC)** and **WebM (Opus)** streams, "Original quality" first, with bitrate and size — saved without conversion (no fake MP3)
- **Fast downloads** — uses your full connection speed instead of YouTube's throttled speed
- Real pause / resume, retry, verified files, Android 7–10 storage support, downloads appear in your gallery and music apps

#### 🎬 Shorts, channels & search
- Endless **Shorts** feed; open a Short from a channel and swipe through **that channel's Shorts**
- Screen stays on while a Short is playing
- **Channels**: Videos, Shorts, Live and posts — scroll all the way to the channel's oldest uploads
- **Search filters**: upload date (last 24 hours, last week, last month, or a custom from/to range) and type (Videos, Shorts, Live)
- Synced lyrics, playlists, comments, live chat, subscriptions with sign-in

#### 📱 Everything else
- Multilingual interface (Arabic, English and more)
- **Android TV** mode with remote (D-pad) navigation
- One universal APK for phones, tablets and TV

<a id="download"></a>

### 📥 Download

[Download the signed freetube v2.6.6 APK](https://github.com/ali-zahafa/freetube/releases/download/v2.6.6/freetube-v2.6.6.apk)

### 🛠️ Build from source

```bash
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk` (JDK 21 and the Android SDK are required).

---

<a id="arabic"></a>

<div dir="rtl">

## العربية

**freetube** تطبيق مجاني ومفتوح المصدر، **بديل لتطبيق يوتيوب** على أندرويد. اتفرّج على فيديوهات يوتيوب والشورتس والبث المباشر **من غير إعلانات**، وكمّل سماع **في الخلفية** والشاشة مقفولة، و**حمّل** الفيديوهات والصوت بأقصى سرعة — من غير ما تحتاج حساب جوجل. وكمان بيشتغل كمشغّل **يوتيوب ميوزك** خفيف، وعلى الموبايل والتابلت و**Android TV**.

بتلاقي في الرئيسية والريلز (Shorts) اقتراحات مبنية على آخر عمليات البحث وسجلّ المشاهدة. القنوات اللي بتتفرّج عليها أكتر أو بتكمّل فيديوهاتها ليها وزن أكبر. لو السجل فاضي، بتظهر اقتراحات عامة. الميزة مجانية وبتشتغل من غير تسجيل دخول.

مبني بـ Kotlin و Jetpack Compose ومشغّل AndroidX Media3 (ExoPlayer).

### الجديد في freetube 2.6.6

انسخ رابط فيديو أو ريل عام من فيسبوك وارجع إلى FreeTube لبدء التنزيل. إذا تعذّر التحميل يمكنك فتح صفحة فيسبوك داخل التطبيق. انسخ رابط أغنية من Spotify لتنزيل الصوت المطابق من يوتيوب بأفضل جودة أصلية متاحة. إذا تعددت النتائج يمكنك اختيار التسجيل. مصدر ملف الصوت هو يوتيوب.

### الجديد في freetube 2.6.4

- تحسين استعادة التشغيل عند رفض روابط يوتيوب أو انتهاء صلاحيتها (HTTP 403). عند توفر بيانات المسار، يتم تشغيل مسارات الصوت والفيديو الاحتياطية عبر DASH ومقاطع النطاق التي ينشئها NewPipe بدلاً من الاعتماد على طلب Progressive واحد فقط. كما يجدد التطبيق استخراج الروابط ويجرب المسارات المتاحة قبل عرض خطأ التشغيل.

### الجديد في freetube 2.6.2

يظهر شريط تقدّم رفيع على صور نتائج البحث والمقترحات لمدة تصل إلى ٩٠ يومًا.

اضغط على نافذة الفيديو المصغّرة ثم على زر السماعة لإغلاق النافذة ومواصلة الاستماع في الخلفية.

### الجديد في freetube 2.6.1

- اختر **فيديو** أو **صوت** في نافذة التحميل لعرض الجودات المناسبة لكل نوع.
- لحفظ مقطع، اختر الجودة ثم **Cut** وحدّد وقت البداية والنهاية بالدقائق والثواني. يعمل القصّ للفيديو والصوت.
- يستخدم التحميل حتى ١٦ طلبًا متوازيًا للملفات والمقاطع عندما يدعم الخادم ذلك، مع شريط تقدّم واحد.
- من إعدادات الجودة، اختر **Auto** أو **High** أو **Data Saver** للصوت. عند توفر عدة مسارات للغة نفسها، يمكنك اختيار جودة الصوت بشكل مستقل عن دقة الفيديو.

### الجديد في freetube 2.6.0

- شغّل الفيديو بالمشغّل الأساسي أو انتقل لمشغّل الويب، وكمّل السماع والشاشة مقفولة. من إشعار التشغيل تقدر تفتح الفيديو السابق أو التالي، أو ترجع وتتقدّم ١٠ ثوانٍ.
- اعرض الترجمة الأصلية والعربية مع بعض. افتح رابط يوتيوب بعد نسخه، وارجع للفيديوهات اللي شفتها من سجل المشاهدة.
- شوف أحدث فيديوهات القناة وبثوثها الأول، واسحب بين صفحات الشورتس عشان توصل لمقاطع أقدم.
- نزّل الفيديو أو الصوت للتشغيل من غير إنترنت. تقدر تتخطّى الفقرات المعلَّمة باستخدام SponsorBlock، وتشوف عناوين وصور مصغّرة بديلة من المجتمع عبر DeArrow لما تكون متاحة.

### ✨ المميزات

#### ▶️ التشغيل
- **يوتيوب بدون إعلانات** ويوتيوب ميوزك، بجودة لحد **4K و HDR** على الأجهزة اللي بتدعمها، مع إمكانية تثبيت الجودة
- **تشغيل في الخلفية** مع زر تشغيل/إيقاف في الإعدادات — كمّل السماع والشاشة مقفولة أو وانت بتستخدم تطبيقات تانية
- **زر "تشغيل في الخلفية"** في الفيديوهات **والشورتس**: يحوّل للصوت بس ويخرجك على الشاشة الرئيسية فوراً — من غير شاشة عائمة
- **إشعار التشغيل بيفضل موجود وقت الإيقاف المؤقت**، وفيه **زر ✕** يوقف التشغيل ويقفل التطبيق كله
- **التحكم من شاشة القفل وسماعات البلوتوث والسماعات السلكية**
- **تركيز صوتي ذكي**: بيوقف وقت المكالمات، بيوطي الصوت مع تعليمات الخرائط، ومش بيرجع يشغل لوحده لو انت اللي وقفته؛ وبيوقف لما السماعة أو البلوتوث يفصل
- **استرجاع تلقائي** بعد انقطاع النت أو انتهاء رابط البث، من نفس المكان
- **مشغّل محسّن**: اختيار الكودك حسب دعم الجهاز (AV1 / VP9 / H.264)، بديل تلقائي لو الكودك فشل، جودة متغيرة بسلاسة، وتقطيع أقل
- **بث مباشر** مع تغيير حقيقي للجودة من الجودات المتاحة في البث
- صورة داخل صورة (PiP)، سرعة التشغيل، الترجمة، لغات الصوت، إيماءات الفيديو، **SponsorBlock**
- شكلين للمشغّل المصغّر وتصميم Liquid Glass

#### ⬇️ التحميل
- **تحميل فيديو من يوتيوب**: لحد 4K / HDR (MP4 أو WebM)، بحجم دقيق (أو تقديري واضح) وأسماء كودك حقيقية
- **تحميل صوت من يوتيوب**: اختار جودة الصوت — ملفات **M4A (AAC)** و **WebM (Opus)** الأصلية، "الجودة الأصلية" أولاً، مع معدل البت والحجم — من غير أي تحويل (مفيش MP3 مزيف)
- **تحميل سريع** — بيستخدم سرعة النت كلها بدل السرعة المحدودة بتاعة يوتيوب
- إيقاف مؤقت واستكمال حقيقي، إعادة محاولة، التحقق من الملف، دعم التخزين على أندرويد 7–10، والتحميلات بتظهر في المعرض وتطبيقات الموسيقى

#### 🎬 الشورتس والقنوات والبحث
- **شورتس** بلا نهاية؛ ولو فتحت شورت من قناة، تقدر تقلّب بين **شورتس القناة دي**
- الشاشة بتفضل منورة طول ما الشورت شغال
- **القنوات**: الفيديوهات والشورتس والبث المباشر والمنشورات — وتقدر تنزل لحد أقدم فيديو في القناة
- **فلاتر البحث**: تاريخ الرفع (آخر 24 ساعة، آخر أسبوع، آخر شهر، أو فترة تختارها من تاريخ لتاريخ) والنوع (فيديوهات، شورتس، بث مباشر)
- كلمات أغاني متزامنة، قوائم تشغيل، تعليقات، شات البث المباشر، والاشتراكات بعد تسجيل الدخول

#### 📱 وكمان
- واجهة بلغات متعددة (عربي وإنجليزي وغيرهم)
- وضع **Android TV** بالريموت
- ملف APK واحد للموبايل والتابلت والتلفزيون

### 📥 التحميل

[تحميل ملف APK الموقّع لإصدار freetube v2.6.6](https://github.com/ali-zahafa/freetube/releases/download/v2.6.6/freetube-v2.6.6.apk)

</div>

---

## Screenshots / صور

<p align="center">
  <img src="docs/screenshots/01-home.webp" width="235" alt="Home" />
  <img src="docs/screenshots/02-shorts.webp" width="235" alt="Shorts" />
  <img src="docs/screenshots/03-player.webp" width="235" alt="Video player" />
  <img src="docs/screenshots/04-music-player.webp" width="235" alt="Music player" />
</p>
<p align="center">
  <img src="docs/screenshots/05-lyrics.webp" width="235" alt="Lyrics" />
  <img src="docs/screenshots/06-download-video.webp" width="235" alt="Download quality" />
  <img src="docs/screenshots/07-downloading.webp" width="235" alt="Downloading" />
  <img src="docs/screenshots/08-settings.webp" width="235" alt="Settings" />
</p>

## Disclaimer / إخلاء مسؤولية

freetube is an independent open-source project and is **not affiliated with, endorsed by, or sponsored by Google LLC or YouTube**. "YouTube" is a trademark of Google LLC and is used here only to describe what the app works with. Content is streamed directly from YouTube for personal use. Provided "as is" under GPL-3.0 without warranty; users are responsible for complying with YouTube's Terms of Service and applicable copyright laws.

<div dir="rtl">

freetube مشروع مستقل مفتوح المصدر، و**مالوش أي علاقة بشركة Google أو YouTube** ولا معتمد منهم. اسم "YouTube" علامة تجارية لشركة Google، ومذكور هنا بس لتوضيح الخدمة اللي التطبيق بيشتغل معاها. المحتوى بيتشغّل مباشرة من يوتيوب للاستخدام الشخصي، والمشروع مقدّم "كما هو" بترخيص GPL-3.0 من غير أي ضمان، والمستخدم مسؤول عن الالتزام بشروط استخدام يوتيوب وقوانين حقوق النشر.

</div>

## Credits / الشكر

- Based on the open-source freetube project by Koustubh12345 (GPL-3.0). / مبني على مشروع freetube مفتوح المصدر (ترخيص GPL-3.0).
- Some ideas and techniques adapted from FlashTube.
- Stream extraction by [NewPipeExtractor](https://github.com/TeamNewPipe/NewPipeExtractor); playback by [AndroidX Media3](https://github.com/androidx/media).

## License / الترخيص

GPL-3.0 — see [LICENSE](LICENSE). / ترخيص GPL-3.0 — راجع ملف [LICENSE](LICENSE).

---

### 🔍 Keywords / كلمات البحث

**English:** YouTube alternative, YouTube app alternative, YouTube without ads, ad-free YouTube, YouTube ad blocker for Android, YouTube background play, play YouTube in background, YouTube with screen off, YouTube Premium alternative, free YouTube Premium features, YouTube downloader, YouTube video downloader, download YouTube videos, YouTube to MP4, YouTube audio downloader, YouTube to M4A, download YouTube music, YouTube Music player, YouTube Music alternative, YouTube Shorts player, YouTube Shorts downloader, YouTube live streams, YouTube Vanced alternative, ReVanced alternative, NewPipe alternative, YouTube client Android, open-source YouTube app, YouTube for Android TV, YouTube PiP, picture in picture YouTube, SponsorBlock, video streaming app, streaming, Android streaming app

<div dir="rtl">

**عربي:** بديل يوتيوب، بديل تطبيق يوتيوب، يوتيوب بدون إعلانات، يوتيوب بلا إعلانات، مانع إعلانات يوتيوب، تشغيل يوتيوب في الخلفية، يوتيوب والشاشة مقفولة، بديل يوتيوب بريميوم، مميزات يوتيوب بريميوم مجاناً، تحميل فيديو من يوتيوب، برنامج تحميل من يوتيوب، تنزيل فيديوهات يوتيوب، تحويل يوتيوب إلى MP4، تحميل صوت من يوتيوب، تحميل أغاني من يوتيوب، يوتيوب ميوزك، بديل يوتيوب ميوزك، تحميل شورتس يوتيوب، شورتس، بث مباشر يوتيوب، مشاهدة مباريات بث مباشر على يوتيوب، بديل يوتيوب فانسد، يوتيوب للأندرويد، يوتيوب للتلفزيون، يوتيوب Android TV، صورة داخل صورة يوتيوب، تطبيق ستريمنج، تطبيق بث، ستريمنج

</div>
