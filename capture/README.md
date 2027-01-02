# FartingAround — native Android (Write / Read)

The Android companion for a fartingaround site, Kotlin + Jetpack Compose.
It has no site built in: on first run, Create asks for your site's address and
capture token (`fa env get CAPTURE_API_TOKEN` on the server). Consume, the
reader, works without one.

**Write** opens on your desk: what you are still working on, then what is out.
A story is written on a page that looks like the story. Photos come first:
take one, pick some, film, record your voice, or write, and each lands where
you are. Three photos in a row make a pile, which can be sorted by hand. Share
photos in from any app, into a new story or one already started. When, where
(a GPS drop with weather + moon phase), tags and cover sit behind one line.

There is nothing to save. A draft is kept on the phone as you write and goes
to the site by itself when you put it down, so a laptop can pick it up. One
button, **Post**, asks who gets it and sends it, now or when there is signal.
Changes to a story that is already out are kept the same way, and its readers
see them when you press **Update**.
The phone edits the same story JSON the web editor at `/admin` does, through
`/api/v1/stories` (see `../docs/api-v1.md`). A story changed on the site and
on the phone asks which one to keep.

**Read** is an RSS/JSON Feed reader that renders `_fartingaround` stories
natively (photo dumps, galleries, maps, audio) and shows everything else as
an article. Subscriptions are OPML, backed up to the site when one is set.

## Why native

- **Uploads survive backgrounding.** Sync runs as a WorkManager foreground
  job, so a 300 MB video keeps going when you switch apps or lock the phone.
- **Share sheet.** Photos/videos/text shared from Google Photos, the camera
  app, a browser… land in a new draft.
- **Full-resolution media.** Photos and videos come from the system camera
  app via `TakePicture`/`CaptureVideo` into our private storage — the real
  original, with the phone's night mode / HDR — not the WebView's
  recompressed file-chooser copy. Audio is AAC `.m4a`.
- **Proper Nominatim User-Agent, proper permissions, no WebView.**

## Project layout

```
capture/
  build.gradle.kts, settings.gradle.kts, gradle/libs.versions.toml
  app/src/main/
    AndroidManifest.xml
    kotlin/org/fartingaround/app/
      CaptureApp.kt          Application: hand-wired singletons, Coil loader
      MainActivity.kt        Compose host
      ShareActivity.kt       ACTION_SEND(_MULTIPLE) → a new story, or one already started
      model/
        Types.kt             Coords, Weather/AstroSnapshot, SyncState, ids
        Story.kt             LocalStory (the doc as JsonObject + pending media)
        StoryDoc.kt          typed, lossless access to the Story JSON; block builders
        Posting.kt           who gets a story, and where it is on its way there
        Typed.kt             what is being typed never loses to a save coming back
      data/
        StoryStore.kt        one JSON file per story, exposed as a StateFlow;
                             one-time import of the old drafts/ folder
        BlobStore.kt         media bytes under filesDir/blobs
        Settings.kt          DataStore: api base, token, ElevenLabs, theme
        MediaInfo.kt         image dims (EXIF-aware), durations
      capture/
        AudioRecorder.kt     MediaRecorder → .m4a
        Location.kt          LocationManager fix + Nominatim reverse geocode
        Weather.kt           Open-Meteo
        Astro.kt             suncalc port: moon phase, sun events
        ImageDerivatives.kt  downscaled JPEGs for full-res R2 photos
      net/ApiClient.kt       OkHttp client for /api/v1 (stories + media), signed PUTs
      sync/
        SyncEngine.kt        media first (placeholders → ids), then POST/PUT with If-Match; 409 → conflict
        SyncWorker.kt        WorkManager foreground job per story
        Transcribe.kt        ElevenLabs Scribe, with word timestamps
      ui/
        AppNav.kt            top bar, tabs, NavHost
        theme/Theme.kt       paper, ink + night-vision palettes
        drafts/              StoriesListScreen (the desk), SharePage, preview
        editor/              StoryEditorScreen (the page), StoryPage (every change to it, and
                             Undo), PageBlock, PageSheets, PostSheet, Sorter, CaptureBar
        settings/, live/
```

The Kotlin package and the `applicationId` are both `org.fartingaround.app`.
Earlier builds used `fun.fartingaround.capture`; Android treats the new id as
a different app, so sync any drafts from an old install before removing it.

## Storage model

Deliberately boring: drafts are JSON documents, one file each
(`filesDir/drafts/<id>.json`), loaded into memory on start and written
atomically on change. That's what the old app did with idb-keyval, and it
means no Room, no KSP, no migrations. Media lives as raw files in
`filesDir/blobs/` keyed by `localBlobId` until sync clears it.

## Building

Requires Android 12+ (minSdk 31). Open `capture/` in Android Studio (the Gradle wrapper is included; the first
sync downloads Gradle 8.13). Then **Run → Run 'app'** with your phone on USB.

If Android Studio flags a dependency version in `gradle/libs.versions.toml`
as unavailable, bump it to the nearest one it suggests — nothing here depends
on an exact number.

Tests are plain JVM tests of the story document and the feed decoding:
`./gradlew testDebugUnitTest`. The GitHub workflow (`.github/workflows/app.yml`)
runs them and builds a debug APK on every change under `capture/`, so a change
that does not compile shows up there.

Release build: `./gradlew assembleRelease`, signed when `FA_KEYSTORE_FILE`,
`FA_KEYSTORE_PASSWORD`, `FA_KEY_ALIAS` and `FA_KEY_PASSWORD` are in the
environment. The workflow does this for every `v*` tag once the four signing
secrets are set (see the top of the workflow file) and attaches the APK to the
GitHub release. The keystore is never in the repository.

## First run

First run (or Settings) → your site's address and the capture token
(`CAPTURE_API_TOKEN` on the site) → **Test connection**. Optionally an
ElevenLabs key for transcription.

Permissions are asked for in context: microphone on first Record, location on
first GPS tap, notifications when the first background sync starts. No camera
permission is needed — the system camera app takes the picture.

## Sync behaviour

Two things send a story, each as a WorkManager job that runs as a foreground
data-sync service so Android won't kill it mid-upload:

- **Post** (or Update, or Take it back) goes on any connection and waits for
  one when there is none. Until the site has it, the stamp is kept beside the
  document (`LocalStory.postTo`), so a waiting story is still a draft and can
  be held back.
- **A story put down** (leaving the page, or the app) saves itself quietly. One
  with film still to go up waits for Wi-Fi. Changes to a posted story go to
  wait beside it on the site (`PUT …/waiting`), where the laptop finds them
  too; its readers see them only after Update. What readers have is kept in
  `LocalStory.posted`, to put it back. Choosing another stamp changes only who
  sees the story (`PUT …/stamp`), unless the changes are sent along. The rules
  are in `../docs/models/waiting-changes.als`.

Each run does the same two steps:

1. Every pending media file is uploaded and its `pending:<id>` placeholder in
   the document replaced with the real value:
   - photo → multipart `POST /api/v1/media/photo` → `imageId`, dimensions and
     private EXIF (time, GPS) land on the dump photo
   - audio / video → `POST /api/v1/media/sign` → `PUT` to the signed URL →
     `POST /api/v1/media/confirm` → the key lands on the block (or on the dump
     photo's `audio`). Audio bytes are kept on the phone for playback and
     transcription.
2. The document: `POST /api/v1/stories` the first time (the site picks the
   slug), afterwards a `PUT` with `If-Match` set to the version this copy was
   based on. A 409 means the story was saved on the
   site in the meantime.

The page then asks which to keep, except when the "other" change is our own
last save, whose answer was lost with the signal.

Words typed while a story is on its way are kept as changes the site doesn't
have yet; they are not posted with it. When the site can't be reached, the
story goes back to waiting and is tried again by itself. Any other failure
stops and is written onto the story, with a **Try again**.

**Bring down what's posted** on the desk fetches posted stories to change them
here. Drafts, and posted stories with changes waiting, come down by
themselves, also when they were started in `/admin`. A
local copy with changes the site doesn't have is never overwritten.

Not on the phone yet (edit on the site): pairs of photos (diptychs). They can
be reordered or removed here but not edited. Astro
galleries are retired: existing ones display and can be reordered or removed,
but can't be edited or added anywhere.

## Things the Capacitor app did that this doesn't

- Run in a laptop browser. It's an Android app now; iterate on a phone or the
  emulator.
