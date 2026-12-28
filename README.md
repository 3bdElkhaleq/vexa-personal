<h1 dir="rtl" align="right">فيكسا</h1>

<p dir="rtl" align="right">مشغل موسيقى للويندوز والأندرويد: بيشغّل مكتبتك من يوتيوب ميوزيك، وبيشغّل كمان الأغاني والملفات اللي على جهازك.</p>

<p dir="rtl" align="right">نسخة الويندوز الأخيرة ونسخة الأندرويد الأخيرة في جدول التحميل تحت، وكل الملفات في صفحة Releases بتاعة الريبو ده.</p>

<h3 dir="rtl" align="right">اللي جوه نسخة الويندوز</h3>

<ul dir="rtl" align="right">
<li>إعدادات كاملة</li>
<li>خلط عشوائي وتكرار</li>
<li>انتقال ناعم بين الأغاني</li>
<li>تخطي الصامت</li>
<li>مؤقت نوم</li>
<li>إيكولايزر 10 باند</li>
<li>Auto Mix</li>
<li>ثيم فاتح يتبع ويندوز، وفيه تبديل يدوي كمان</li>
<li>سرعة تشغيل من 0.75 لـ 2</li>
<li>تشغيل أغاني من جهازك</li>
</ul>

<h3 dir="rtl" align="right">اللي جوه نسخة الأندرويد</h3>

<p dir="rtl" align="right">نفس المكتبة ونفس المشغل على الموبايل، بواجهة زجاجية، وثيم فاتح وداكن، وتوفير بيانات، وتحميل، و Listen Together.</p>

## Download

| File | Size | Platform | What it is |
| --- | --- | --- | --- |
| [Vexa-portable.zip](https://github.com/3bdElkhaleq/vexa-personal/releases/download/v2.1.0-windows/Vexa-portable.zip) | 109.1 MiB | Windows | Portable: unzip, run `Vexa.exe`, nothing to install |
| [Vexa-2.1.0.msi](https://github.com/3bdElkhaleq/vexa-personal/releases/download/v2.1.0-windows/Vexa-2.1.0.msi) | 109.4 MiB | Windows | Per-user installer, installs to `%LOCALAPPDATA%\Vexa` |
| [Vexa-2.1.0.exe](https://github.com/3bdElkhaleq/vexa-personal/releases/download/v2.1.0-windows/Vexa-2.1.0.exe) | 110.0 MiB | Windows | Standard installer |
| [app-vexa-arm64-v8a-release.apk](https://github.com/3bdElkhaleq/vexa-personal/releases/download/v2.1.0-android/app-vexa-arm64-v8a-release.apk) | 43.6 MiB | Android | APK for arm64 phones, the one to take |
| [app-vexa-universal-release.apk](https://github.com/3bdElkhaleq/vexa-personal/releases/download/v2.1.0-android/app-vexa-universal-release.apk) | 82.3 MiB | Android | Installs on any phone |

Release pages: [Vexa for Windows 2.1.0](https://github.com/3bdElkhaleq/vexa-personal/releases/tag/v2.1.0-windows) and [Vexa Android 2.1.0](https://github.com/3bdElkhaleq/vexa-personal/releases/tag/v2.1.0-android).

Both apps check these releases on launch and tell you when a newer version exists; nothing downloads or installs by itself.

## Screenshots

Captures of the Windows app running on a build machine, 1340x780.

![Home](docs/screenshots/home.png)

![Search](docs/screenshots/search.png)

![Library](docs/screenshots/library.png)

![Player](docs/screenshots/player.png)

![Settings](docs/screenshots/settings.png)

![Playing a file from this PC](docs/screenshots/local-files.png)

The red line in the player panel of the settings and local-files shots is the build machine, not the app: that machine has no sound card and YouTube blocks anonymous playback from its IP. Audio output still has to be checked on a normal PC.

## Vexa

A music player for Windows and Android: your YouTube Music library plus the audio files on your own computer, in one warm frosted-glass interface.

The Windows build has settings, shuffle and repeat, crossfade between tracks, skip silence, a sleep timer, a 10-band equalizer, Auto Mix, a light theme that follows Windows (or a manual switch), playback speed from 0.75x to 2x, and playing music from your own disk.

The Android build in this same repo is the same library and player with the glass look, data saver, downloads and Listen Together.

Builds are made from this repo with GitHub Actions: the `desktop` branch builds the Windows installers, the Android branches build the APK.

---

Vexa is a modified version of [BitChord](https://github.com/kushagrasinghx/BitChord), licensed under [GPL-3.0](LICENSE).
