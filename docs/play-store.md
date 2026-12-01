# Publishing on Google Play

Everything Google Play asks for, ready to paste, and the steps that are yours in the Play Console.

## The build

- **Package name:** `com.mushafwarsh.android` (permanent once published)
- **Version:** 1.0.0 (version code 3). Raise `versionCode` in `androidApp/build.gradle.kts` for every upload.
- **Targets:** Android 16 (API 36), as Play requires of new apps; runs on Android 7.0 and later.
- **Bundle:** `./gradlew :androidApp:bundleRelease` writes `androidApp/build/outputs/bundle/release/androidApp-release.aab`.
  It's signed with the upload key (`tools/make-upload-key.sh`, made once; keep the key file and its password
  backed up). Before building on a fresh clone, run `tools/make-pages.py` (the pages are bundled).
- **Play App Signing:** Google keeps the key that signs what users install; yours only signs uploads.
  If the upload key is ever lost, Play support can reset it.

## Store listing

**App name** (30 characters max)
- Arabic: مصحف ورش — Mushaf Warsh
- English: Mushaf Warsh — Warsh Quran

**Short description** (80 max)
- Arabic: مصحف ورش عن نافع برواية الأزرق: قراءة، تلاوة، تفسير، الأحزاب والأثمان، دون إنترنت.
- English: The Warsh muṣḥaf to read and listen to, with tafsīr, aḥzāb and eighths — offline.

**Full description** (4000 max)

Arabic:

> مصحف ورش عن نافع، صفحةً صفحة كما طُبع، يُقرأ دون اتصال بالإنترنت.
>
> • المصحف كاملاً في التطبيق (604 صفحة) بخط واضح، يملأ الشاشة دون تمطيط، مع تقليب الصفحة كالكتاب.
> • التلاوة بأصوات قرّاء رواية ورش، مع تمييز الآية المتلوّة وتقليب الصفحة تلقائياً.
> • تلاوة الجزء أو الحزب أو الربع أو الثمن، وتكرار الآية والمقطع للحفظ.
> • فهرس السور والأجزاء والأحزاب، مع أول كلمات كل ثمن.
> • التفسير الميسّر مضمّن، وتفاسير أخرى للتنزيل.
> • البحث في القرآن، والعلامات، ومتون التجويد والقراءات.
> • الوضع الداكن بصفحات ليلية مريحة، والورق العاجي، والأرقام العربية.
> • يعمل على الهواتف والأجهزة اللوحية، ويحفظ موضع القراءة.

English:

> The Warsh ʿan Nāfiʿ muṣḥaf, page by page as printed, readable with no connection.
>
> • The whole muṣḥaf inside the app (604 pages), filling the screen without stretching, turned like a book.
> • Recitation by Warsh reciters, the āyah highlighted as it's recited and the page turning by itself.
> • Recite a juzʾ, ḥizb, quarter or eighth; repeat each āyah or the whole passage to memorise.
> • Index by sūrah, juzʾ and ḥizb, with the opening words of every eighth.
> • al-Tafsīr al-Muyassar included; more tafāsīr to download.
> • Search the Qur'an, bookmarks, and the classic tajwīd and qirāʾāt texts.
> • Dark mode with restful night pages, sepia paper, Arabic-Indic digits.
> • Phones and tablets; it remembers where you were reading.

**Category:** Books & Reference. **Tags:** Quran, Islam, Warsh.
**Contact email:** required, shown publicly — use one you're happy to publish.

**Graphics**
- App icon: 512 × 512 PNG (Play uses the app's own icon).
- Feature graphic: 1024 × 500 PNG.
- Phone screenshots: 2–8, portrait (from the S25: the book, the index, the aḥzāb, the player, dark mode).
- Tablet screenshots (optional, recommended): 7" and 10".

## Questionnaires in the Play Console

- **Privacy policy URL:** required (the text is below; it must be on a public web page).
- **App access:** everything is available without an account.
- **Ads:** no ads.
- **Content rating:** answer the questionnaire — religious reference content, no violence, no user content → rated for everyone.
- **Target audience:** all ages is fine, but choosing ages under 13 adds the Families policy requirements;
  "13 and over" is simplest unless children are a target.
- **Data safety:** no data collected or shared. The app downloads pages, recitations and tafāsīr from
  servers (encrypted in transit) but sends no personal data; settings and bookmarks stay on the device.
- **News app / COVID / financial features / government:** no.
- **Foreground service (media playback):** declare it — "plays Qur'an recitation chosen by the user, with
  controls in the notification, while the screen is off".

## Privacy policy

> **Mushaf Warsh — Privacy policy**
>
> Mushaf Warsh does not collect, store or share any personal information.
>
> - The app has no accounts, no advertising and no analytics.
> - Your reading position, bookmarks and settings are kept only on your device.
> - To play recitations and download tafāsīr, the app fetches those files from the internet. These
>   requests carry no information about you beyond what any download does (your device's network
>   address, seen by the server that sends the file).
> - Nothing is sent to us or to third parties.
>
> Contact: [your email]

العربية:

> **مصحف ورش — سياسة الخصوصية**
>
> لا يجمع تطبيق مصحف ورش أي معلومات شخصية ولا يحفظها ولا يشاركها.
>
> - لا حسابات ولا إعلانات ولا تحليلات.
> - موضع القراءة والعلامات والإعدادات تبقى على جهازك وحده.
> - لتشغيل التلاوات وتنزيل التفاسير يجلب التطبيق تلك الملفات من الإنترنت، دون إرسال أي معلومات عنك
>   سوى ما يلزم أي تنزيل (عنوان جهازك على الشبكة، يراه الخادم الذي يرسل الملف).
> - لا يُرسل شيء إلينا ولا إلى أي طرف آخر.
>
> للتواصل: [بريدك]

## Steps in the Play Console (yours)

1. Create a Google Play developer account (one-time US$25; identity verification can take a few days).
2. **Create app** → name, default language Arabic, App, Free → accept the declarations.
3. Fill **Store listing** (above), **App content** questionnaires (above), and the privacy policy URL.
4. **Testing → Internal testing** → create a release → upload the `.aab` → accept Play App Signing → add
   testers (your email, friends) → roll out. Try it from Play on the S25.
5. New personal developer accounts must run a **closed test with at least 12 testers for 14 days**
   before they can apply for production. Then **Production** → create a release from the tested
   bundle → send for review (usually a few days).
