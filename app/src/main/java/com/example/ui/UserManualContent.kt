package com.example.ui

import androidx.compose.runtime.Immutable

enum class ManualLanguage {
  ENGLISH,
  BANGLA,
}

@Immutable
data class ManualBullet(
  val title: String,
  val detail: String,
)

@Immutable
data class ManualSectionData(
  val id: String,
  val badge: String,
  val title: String,
  val summary: String,
  val bullets: List<ManualBullet>,
  val exampleTitle: String? = null,
  val exampleCode: String? = null,
)

/**
 * Offline bilingual (English & Bangla) user manual content for VoxScript Studio.
 * Zero network calls, zero external dependencies.
 */
object UserManualContent {

  fun sectionsFor(language: ManualLanguage): List<ManualSectionData> =
    when (language) {
      ManualLanguage.ENGLISH -> englishSections
      ManualLanguage.BANGLA -> banglaSections
    }

  private val englishSections: List<ManualSectionData> =
    listOf(
      ManualSectionData(
        id = "script_tags",
        badge = "01",
        title = "Script & Multi-Voice Tags",
        summary =
          "Write or paste your script in the editor, pick a Parse Mode, and tap Parse Text to split it into speaker-assigned segments.",
        bullets =
          listOf(
            ManualBullet(
              title = "Speaker Tags Mode",
              detail =
                "Use [Speaker]: text or [Speaker] - text. Multiple tags on one line and multi-line paragraphs under a tag are parsed automatically.",
            ),
            ManualBullet(
              title = "Paragraphs & Lines Modes",
              detail =
                "Choose Paragraphs to split on blank lines, or Lines to turn every non-empty line into its own playable segment.",
            ),
            ManualBullet(
              title = "Smart Voice Mapping",
              detail =
                "Tags like [Bengali] or Bengali script auto-map to available Bengali voices. Numbered tags like [Voice 1], [Voice 2] distribute across voices with safe fallback.",
            ),
          ),
        exampleTitle = "Example Multi-Voice Script",
        exampleCode =
          """
          [Narrator]: Welcome to VoxScript Studio.
          [Voice 2] - Each speaker can use a different voice and speed!
          [বাংলা]: বাংলা ও ইংরেজি ভয়েস একসাথে ব্যবহার করুন।
          """.trimIndent(),
      ),
      ManualSectionData(
        id = "api_voices",
        badge = "02",
        title = "Device TTS & Custom HTTP APIs",
        summary =
          "VoxScript works 100% free out-of-the-box with your phone's built-in TTS, and optionally connects to any self-hosted or custom HTTP TTS endpoint.",
        bullets =
          listOf(
            ManualBullet(
              title = "Built-in Free Device TTS",
              detail =
                "Open API & Voices to inspect installed OS voices (English, Bengali, etc.) and tap Test Device TTS to confirm offline readiness.",
            ),
            ManualBullet(
              title = "Adding a Custom HTTP API",
              detail =
                "Tap Add API and enter Provider Name, Base URL (http:// or https://), Endpoint Path (e.g. /v1/audio/speech or /v1/text-to-speech/{voice_id}), and optional Auth Header + Key.",
            ),
            ManualBullet(
              title = "Testing, Priority & Fallback",
              detail =
                "Tap Test on any card to verify reachability and auth. Use the Up/Down arrows to set priority (#1 first). If an API fails, times out, or hits 429 rate-limit, VoxScript automatically falls back down the list and back to Device TTS.",
            ),
          ),
        exampleTitle = "Example Custom API Fields",
        exampleCode =
          """
          Name: Local Piper Server
          Base URL: http://192.168.1.25:5000
          Endpoint: /api/tts  |  Template: Generic JSON
          Auth: Leave API Key blank for local servers, or use Header "Authorization" + Prefix "Bearer".
          """.trimIndent(),
      ),
      ManualSectionData(
        id = "playback_cache",
        badge = "03",
        title = "Sequential Playback, Controls & Cache",
        summary =
          "Engineered for low RAM and battery life: segments are synthesized 1–2 at a time and cached locally by text, voice, rate, and pitch.",
        bullets =
          listOf(
            ManualBullet(
              title = "Per-Segment Controls",
              detail =
                "Tap a segment's text to edit it, tap the Voice button to switch voices, use +/- steppers for Pitch (0.5x–2.0x), Rate (0.5x–2.0x), and Pause silence (0–5000 ms), or open the menu to Split, Merge, or Delete.",
            ),
            ManualBullet(
              title = "Sticky Bottom Player",
              detail =
                "Use Play/Pause, Stop, Skip Previous, and Skip Next in the bottom bar, or tap Play on any segment card to start sequentially from that line.",
            ),
            ManualBullet(
              title = "Smart Local Cache",
              detail =
                "Replaying unchanged lines reuses cached audio instantly (Cached badge). Changing only Pause or Speaker Label keeps the cache; changing text, voice, pitch, or rate refreshes only that segment. Clear cache anytime in API & Voices.",
            ),
          ),
      ),
      ManualSectionData(
        id = "troubleshooting",
        badge = "04",
        title = "Quick Troubleshooting",
        summary =
          "Fast fixes for common voice, API, or playback questions.",
        bullets =
          listOf(
            ManualBullet(
              title = "No sound or Bengali voice missing?",
              detail =
                "Open Android System Settings > Accessibility / Language > Text-to-Speech output and install Google Speech Services English/Bengali offline voice data, then tap Test Device TTS.",
            ),
            ManualBullet(
              title = "Auth (401/403) or Network error?",
              detail =
                "Confirm Base URL starts with http:// or https:// without trailing typos, check Endpoint Path, and verify Auth Header (e.g. Bearer vs xi-api-key with empty prefix).",
            ),
            ManualBullet(
              title = "Rate-limit (429) or timeout?",
              detail =
                "Increase Timeout (ms) in the API editor, keep a backup provider enabled at #2, or rely on automatic Built-in Device TTS fallback.",
            ),
            ManualBullet(
              title = "App storage growing or audio outdated?",
              detail =
                "Go to API & Voices > Local Audio Cache and tap Clear Cache to free space cleanly without losing your script.",
            ),
          ),
      ),
    )

  private val banglaSections: List<ManualSectionData> =
    listOf(
      ManualSectionData(
        id = "script_tags",
        badge = "০১",
        title = "স্ক্রিপ্ট ও মাল্টি-ভয়েস ট্যাগ",
        summary =
          "এডিটরে আপনার স্ক্রিপ্ট লিখুন বা পেস্ট করুন, Parse Mode বেছে নিন এবং Parse Text বাটনে চাপ দিয়ে আলাদা আলাদা ভয়েস সেগমেন্ট তৈরি করুন।",
        bullets =
          listOf(
            ManualBullet(
              title = "Speaker Tags মোড",
              detail =
                "[Speaker]: লেখা অথবা [Speaker] - লেখা ফরম্যাট ব্যবহার করুন। একই লাইনে একাধিক ট্যাগ এবং একটি ট্যাগের নিচে একাধিক লাইন স্বয়ংক্রিয়ভাবে পার্স হয়।",
            ),
            ManualBullet(
              title = "Paragraphs ও Lines মোড",
              detail =
                "ফাঁকা লাইন অনুযায়ী ভাগ করতে Paragraphs এবং প্রতি লাইন আলাদা সেগমেন্ট করতে Lines মোড ব্যবহার করুন।",
            ),
            ManualBullet(
              title = "স্মার্ট ভয়েস ম্যাপিং",
              detail =
                "[বাংলা] ট্যাগ বা বাংলা লেখা থাকলে স্বয়ংক্রিয়ভাবে বাংলা ভয়েস নির্বাচিত হয়। [Voice 1], [Voice 2] থাকলে আলাদা ভয়েস ও নিরাপদ ফলব্যাক সেট হয়।",
            ),
          ),
        exampleTitle = "মাল্টি-ভয়েস স্ক্রিপ্ট উদাহরণ",
        exampleCode =
          """
          [Narrator]: Welcome to VoxScript Studio.
          [Voice 2] - প্রতিটি স্পিকারের জন্য আলাদা ভয়েস ও স্পিড সেট করা যায়!
          [বাংলা]: বাংলা ও ইংরেজি ভয়েস সহজেই একসাথে শুনুন।
          """.trimIndent(),
      ),
      ManualSectionData(
        id = "api_voices",
        badge = "০২",
        title = "ডিভাইস TTS ও কাস্টম HTTP API সংযোগ",
        summary =
          "VoxScript ফোনের ফ্রি বিল্ট-ইন TTS দিয়ে কোনো খরচ ছাড়াই কাজ করে, এবং চাইলে নিজস্ব বা কাস্টম HTTP TTS API-ও যুক্ত করতে পারবেন।",
        bullets =
          listOf(
            ManualBullet(
              title = "ফ্রি বিল্ট-ইন ডিভাইস TTS",
              detail =
                "API & Voices স্ক্রিনে ফোনে ইনস্টল করা ইংরেজি ও বাংলা ভয়েসগুলো দেখুন এবং Test Device TTS চেপে অফলাইন স্ট্যাটাস যাচাই করুন।",
            ),
            ManualBullet(
              title = "কাস্টম HTTP API যোগ করা",
              detail =
                "Add API বাটনে চাপ দিয়ে Provider Name, Base URL (http:// বা https://), Endpoint Path (যেমন /v1/audio/speech বা /api/tts) এবং প্রয়োজন হলে Auth Header ও API Key দিন।",
            ),
            ManualBullet(
              title = "টেস্ট, প্রায়োরিটি ও স্বয়ংক্রিয় ফলব্যাক",
              detail =
                "প্রতিটি কার্ডে Test চেপে সংযোগ যাচাই করুন। Up/Down তীর দিয়ে প্রায়োরিটি (#1 আগে) ঠিক করুন। কোনো API ব্যর্থ হলে বা 429 রেট-লিমিটে পড়লে স্বয়ংক্রিয়ভাবে পরের API বা ডিভাইস TTS-এ ফলব্যাক হবে।",
            ),
          ),
        exampleTitle = "কাস্টম API সেটআপ উদাহরণ",
        exampleCode =
          """
          Name: Local Piper Server
          Base URL: http://192.168.1.25:5000
          Endpoint: /api/tts  |  Template: Generic JSON
          Auth: লোকাল সার্ভারের জন্য API Key ফাঁকা রাখুন, অথবা Header "Authorization" ও Prefix "Bearer" দিন।
          """.trimIndent(),
      ),
      ManualSectionData(
        id = "playback_cache",
        badge = "০৩",
        title = "সিকোয়েন্সিয়াল প্লেব্যাক, কন্ট্রোল ও ক্যাশ",
        summary =
          "কম RAM ও ব্যাটারি সাশ্রয়ের জন্য একবারে ১–২টি সেগমেন্ট প্রসেস হয় এবং টেক্সট, ভয়েস, রেট ও পিচ অনুযায়ী লোকালে ক্যাশ থাকে।",
        bullets =
          listOf(
            ManualBullet(
              title = "প্রতি সেগমেন্টের কন্ট্রোল",
              detail =
                "লেখা এডিট করতে সেগমেন্টের টেক্সটে ট্যাপ করুন, ভয়েস বদলাতে Voice বাটনে ট্যাপ করুন, +/- দিয়ে Pitch, Rate ও Pause (0–5000 ms) সেট করুন, আর মেনু থেকে Split, Merge বা Delete করুন।",
            ),
            ManualBullet(
              title = "নিচের স্টিকি প্লেয়ার বার",
              detail =
                "নিচের বার থেকে Play/Pause, Stop, Previous, Next নিয়ন্ত্রণ করুন অথবা যেকোনো সেগমেন্ট কার্ডের Play বাটনে ট্যাপ করে সেখান থেকেই শোনা শুরু করুন।",
            ),
            ManualBullet(
              title = "স্মার্ট লোকাল ক্যাশ",
              detail =
                "অপরিবর্তিত লাইন পুনরায় চালালে ক্যাশ থেকে সাথে সাথে বাজে (Cached ব্যাজ)। শুধু Pause বা Speaker নাম বদলালে ক্যাশ নষ্ট হয় না। API & Voices থেকে ক্যাশ সাইজ দেখা ও পরিষ্কার করা যায়।",
            ),
          ),
      ),
      ManualSectionData(
        id = "troubleshooting",
        badge = "০৪",
        title = "দ্রুত সমস্যা সমাধান (Troubleshooting)",
        summary =
          "ভয়েস, API বা প্লেব্যাক সম্পর্কিত সাধারণ সমস্যার দ্রুত সমাধান।",
        bullets =
          listOf(
            ManualBullet(
              title = "আওয়াজ শোনা যাচ্ছে না বা বাংলা ভয়েস নেই?",
              detail =
                "ফোনের Settings > Text-to-Speech output থেকে Google Speech Services-এর English/Bengali অফলাইন ভয়েস ডেটা ডাউনলোড করুন এবং Test Device TTS চাপুন।",
            ),
            ManualBullet(
              title = "Auth (401/403) বা Network ত্রুটি দেখাচ্ছে?",
              detail =
                "Base URL-এ http:// বা https:// ঠিক আছে কিনা, Endpoint Path সঠিক কিনা এবং Auth Header/Prefix (যেমন Bearer বনাম xi-api-key) মিলছে কিনা দেখে আবার Test করুন।",
            ),
            ManualBullet(
              title = "রেট-লিমিট (429) বা টাইমআউট হচ্ছে?",
              detail =
                "API এডিটরে Timeout (ms) বাড়ান, #2 প্রায়োরিটিতে একটি ব্যাকআপ API রাখুন, অথবা বিল্ট-ইন ডিভাইস TTS ফলব্যাক সক্রিয় রাখুন।",
            ),
            ManualBullet(
              title = "স্টোরেজ কমাতে বা পুরোনো অডিও সরাতে চান?",
              detail =
                "API & Voices > Local Audio Cache অংশে গিয়ে Clear Cache চাপুন—আপনার স্ক্রিপ্ট অক্ষত রেখেই ক্যাশ ফাইল পরিষ্কার হয়ে যাবে।",
            ),
          ),
      ),
    )
}
