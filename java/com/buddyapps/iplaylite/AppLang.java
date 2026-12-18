package com.buddyapps.iplaylite;

import android.content.Context;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Runtime localization helper for iPlay (English, Hindi, Bengali, Marathi,
 * Tamil, Telugu, Spanish, and Arabic). Translates Settings, main navigation,
 * search/filter chrome, dialogs, and player controls without requiring restarts.
 */
public final class AppLang {
    private static final Map<String, Map<String, String>> DICTS = new HashMap<>();

    static {
        // ---- हिन्दी (Hindi) ----
        Map<String, String> hi = new HashMap<>();
        hi.put("iPlay Lite Settings", "iPlay Lite सेटिंग्स");
        hi.put("Equalizer & 3D", "इक्वलाइज़र और 3D");
        hi.put("EQUALIZER & 3D", "इक्वलाइज़र और 3D");
        hi.put("UI & Themes", "UI और थीम");
        hi.put("Video Playback", "वीडियो प्लेबैक");
        hi.put("Gestures & Controls", "जेस्चर और कंट्रोल");
        hi.put("Library", "लाइब्रेरी");
        hi.put("Storage & Battery", "स्टोरेज और बैटरी");
        hi.put("Live IPTV (M3U)", "लाइव IPTV (M3U)");
        hi.put("App Updates (GitHub)", "ऐप अपडेट (GitHub)");
        hi.put("SOUND LAB", "साउंड लैब");
        hi.put("UI & THEMES", "UI और थीम");
        hi.put("VIDEO PLAYBACK", "वीडियो प्लेबैक");
        hi.put("GESTURES & CONTROLS", "जेस्चर और कंट्रोल");
        hi.put("LIBRARY", "लाइब्रेरी");
        hi.put("STORAGE & BATTERY", "स्टोरेज और बैटरी");
        hi.put("LIVE IPTV (INDIA & CUSTOM M3U)", "लाइव IPTV (इंडिया और M3U)");
        hi.put("APP UPDATES (GITHUB)", "ऐप अपडेट (GITHUB)");
        hi.put("🌐 App Language", "🌐 ऐप की भाषा");
        hi.put("App Language", "ऐप की भाषा");
        hi.put("Language & Appearance", "भाषा और रूप-रंग");
        hi.put("Choose display language for menus, tabs & player controls", "मेनू, टैब और प्लेयर कंट्रोल की भाषा चुनें");
        hi.put("🎨 App Theme Studio", "🎨 ऐप थीम स्टूडियो");
        hi.put("Themes & Player Appearance", "थीम और प्लेयर का रूप");
        hi.put("Bottom Navigation", "नीचे का नेविगेशन बार");
        hi.put("Show IPTV Tab", "IPTV टैब दिखाएं");
        hi.put("Display IPTV in the bottom navigation bar", "नीचे के बार में IPTV टैब दिखाएं");
        hi.put("Show Radio Tab", "रेडियो टैब दिखाएं");
        hi.put("Display Radio in the bottom navigation bar", "नीचे के बार में रेडियो टैब दिखाएं");
        hi.put("↕ Customize Bottom Navigation", "↕ नेविगेशन बार कस्टमाइज करें");
        hi.put("Move tabs forward or backward and reset to the default order", "टैब को आगे-पीछे करें या डिफ़ॉल्ट क्रम पर रीसेट करें");
        hi.put("Player Timeline Slider", "प्लेयर टाइमलाइन स्लाइडर");
        hi.put("Show Clock & Battery in Player", "प्लेयर में समय और बैटरी दिखाएं");
        hi.put("Display live time and battery percentage inside fullscreen player", "फ़ुलस्क्रीन प्लेयर में लाइव समय और बैटरी प्रतिशत दिखाएं");
        hi.put("Music Visualizer Overlay", "म्यूज़िक विज़ुअलाइज़र ओवरले");
        hi.put("Music Visualizer Style", "म्यूज़िक विज़ुअलाइज़र स्टाइल");
        hi.put("Visualizer Color Palette", "विज़ुअलाइज़र रंग पैलेट");
        hi.put("Default Studio Fallback Cover", "डिफ़ॉल्ट स्टूडियो कवर");
        hi.put("Screen & Picture Enhancement", "स्क्रीन और पिक्चर क्वालिटी");
        hi.put("Auto-Rotation Mode", "ऑटो-रोटेशन मोड");
        hi.put("Default Aspect Ratio", "डिफ़ॉल्ट आस्पेक्ट रेशियो");
        hi.put("Video Enhance HD Preset", "वीडियो HD एन्हांस प्रीसेट");
        hi.put("Default Video Decoder", "डिफ़ॉल्ट वीडियो डिकोडर");
        hi.put("Default Playback Speed", "डिफ़ॉल्ट प्लेबैक स्पीड");
        hi.put("Preferred Audio Track Language", "पसंदीदा ऑडियो ट्रैक भाषा");
        hi.put("Hardware & Playback", "हार्डवेयर और प्लेबैक");
        hi.put("Inline Video Preview", "लिस्ट में ऑटो वीडियो प्रीव्यू");
        hi.put("Adaptive Auto-Brightness (Video)", "ऑटो ब्राइटनेस (वीडियो)");
        hi.put("Background Audio Playback", "बैकग्राउंड ऑडियो प्लेबैक");
        hi.put("Picture-in-Picture (PiP)", "पिक्चर-इन-पिक्चर (PiP)");
        hi.put("Auto Play Next Item", "अगला वीडियो/गाना अपने-आप चलाएं");
        hi.put("Swipe Edge Gestures (Volume & Brightness)", "साइड स्वाइप जेस्चर (आवाज़ और चमक)");
        hi.put("Tap & Hold 2x Speed", "दबाए रखने पर 2x स्पीड");
        hi.put("Double-Tap Seek Step", "डबल-टैप स्किप समय");
        hi.put("Pinch to Zoom Video", "पिंच करके वीडियो ज़ूम करें");
        hi.put("Show Short Clips (< 60s)", "छोटी क्लिप्स (< 60s) दिखाएं");
        hi.put("Rescan Media Folders", "मीडिया फ़ोल्डर दोबारा स्कैन करें");
        hi.put("Manage Private Vault PIN", "प्राइवेट वॉल्ट PIN मैनेज करें");
        hi.put("Manage & Delete Device Media", "फ़ाइलें और वीडियो डिलीट मैनेजर");
        hi.put("Clear Thumbnail & Logo Cache", "थंबनेल और लोगो कैश साफ़ करें");
        hi.put("Zero Background Battery Mode", "ज़ीरो बैकग्राउंड बैटरी मोड");
        hi.put("Auto Update Check (GitHub)", "ऑटो अपडेट जांच (GitHub)");
        hi.put("⬆ Check for Updates Now", "⬆ अभी अपडेट जांचें");
        hi.put("Recent", "हाल ही में");
        hi.put("Folders", "फ़ोल्डर");
        hi.put("Music", "संगीत");
        hi.put("Playlists", "प्लेलिस्ट");
        hi.put("IPTV", "IPTV");
        hi.put("All", "सभी");
        hi.put("Radio", "रेडियो");
        hi.put("☑ Select", "☑ चुनें");
        hi.put("Select All", "सभी चुनें");
        hi.put("Delete", "डिलीट");
        hi.put("Cancel", "रद्द करें");
        hi.put("Settings", "सेटिंग्स");
        hi.put("Search videos, music, or folders…", "वीडियो, संगीत या फ़ोल्डर खोजें…");
        hi.put("Search songs, artists, or albums…", "गाने, कलाकार या एल्बम खोजें…");
        hi.put("Search channels or groups…", "चैनल या कैटेगरी खोजें…");
        hi.put("Search global radio stations by name…", "रेडियो स्टेशन नाम से खोजें…");
        hi.put("Search folders or media…", "फ़ोल्डर या मीडिया खोजें…");
        hi.put("Search playlists or media…", "प्लेलिस्ट या मीडिया खोजें…");
        hi.put("All Recent", "सभी हाल के");
        hi.put("Downloads", "डाउनलोड");
        hi.put("7 Days", "7 दिन");
        hi.put("Today", "आज");
        hi.put("Downloaded Videos", "डाउनलोड किए गए वीडियो");
        hi.put("Last 7 Days", "पिछले 7 दिन");
        hi.put("🗑 Delete", "🗑 डिलीट");
        hi.put("0 selected", "0 चुने गए");
        hi.put("📡 Buffering…", "📡 बफ़रिंग…");
        hi.put("📡 Checking stream…", "📡 स्ट्रीम जाँच रहे हैं…");
        hi.put("⌃ Swipe up for Similar Channels", "⌃ मिलते-जुलते चैनल के लिए ऊपर स्वाइप करें");
        hi.put("Auto", "ऑटो");
        hi.put("Manual", "मैनुअल");
        hi.put("Channels", "चैनल");
        hi.put("Reconnect", "फिर जोड़ें");
        hi.put("Similar", "मिलते-जुलते");
        hi.put("Quality", "क्वालिटी");
        hi.put("Speed", "स्पीड");
        hi.put("Subtitles", "सबटाइटल");
        hi.put("Audio", "ऑडियो");
        hi.put("Lock", "लॉक");
        hi.put("Sleep", "स्लीप");
        hi.put("Language updated", "भाषा बदल दी गई");
        DICTS.put("hi", hi);

        // ---- বাংলা (Bengali) ----
        Map<String, String> bn = new HashMap<>();
        bn.put("iPlay Lite Settings", "iPlay Lite সেটিংস");
        bn.put("Equalizer & 3D", "ইকুয়ালাইজার ও 3D");
        bn.put("EQUALIZER & 3D", "ইকুয়ালাইজার ও 3D");
        bn.put("UI & Themes", "UI ও থিম");
        bn.put("Video Playback", "ভিডিও প্লেব্যাক");
        bn.put("Gestures & Controls", "জেসচার ও কন্ট্রোল");
        bn.put("Library", "লাইব্রেরি");
        bn.put("Storage & Battery", "স্টোরেজ ও ব্যাটারি");
        bn.put("Live IPTV (M3U)", "লাইভ IPTV (M3U)");
        bn.put("App Updates (GitHub)", "অ্যাপ আপডেট (GitHub)");
        bn.put("SOUND LAB", "সাউন্ড ল্যাব");
        bn.put("UI & THEMES", "UI ও থিম");
        bn.put("VIDEO PLAYBACK", "ভিডিও প্লেব্যাক");
        bn.put("GESTURES & CONTROLS", "জেসচার ও কন্ট্রোল");
        bn.put("LIBRARY", "লাইব্রেরি");
        bn.put("STORAGE & BATTERY", "স্টোরেজ ও ব্যাটারি");
        bn.put("LIVE IPTV (INDIA & CUSTOM M3U)", "লাইভ IPTV (ইন্ডিয়া ও M3U)");
        bn.put("APP UPDATES (GITHUB)", "অ্যাপ আপডেট (GITHUB)");
        bn.put("🌐 App Language", "🌐 অ্যাপের ভাষা");
        bn.put("App Language", "অ্যাপের ভাষা");
        bn.put("Language & Appearance", "ভাষা ও চেহারা");
        bn.put("Choose display language for menus, tabs & player controls", "মেনু, ট্যাব এবং প্লেয়ার কন্ট্রোলের ভাষা বেছে নিন");
        bn.put("Recent", "সাম্প্রতিক");
        bn.put("Folders", "ফোল্ডার");
        bn.put("Music", "মিউজিক");
        bn.put("Playlists", "প্লেলিস্ট");
        bn.put("IPTV", "IPTV");
        bn.put("All", "সব");
        bn.put("Radio", "রেডিও");
        bn.put("☑ Select", "☑ বাছাই");
        bn.put("Select All", "সব বাছুন");
        bn.put("Delete", "মুছুন");
        bn.put("Cancel", "বাতিল");
        bn.put("📡 Buffering…", "📡 বাফারিং…");
        bn.put("📡 Checking stream…", "📡 স্ট্রিম যাচাই হচ্ছে…");
        bn.put("Search videos, music, or folders…", "ভিডিও, গান বা ফোল্ডার খুঁজুন…");
        bn.put("Search channels or groups…", "চ্যানেল বা ক্যাটাগরি খুঁজুন…");
        bn.put("All Recent", "সব সাম্প্রতিক");
        bn.put("Downloads", "ডাউনলোড");
        bn.put("Today", "আজ");
        bn.put("🗑 Delete", "🗑 মুছুন");
        bn.put("Language updated", "ভাষা পরিবর্তিত হয়েছে");
        DICTS.put("bn", bn);

        // ---- मराठी (Marathi) ----
        Map<String, String> mr = new HashMap<>();
        mr.put("iPlay Lite Settings", "iPlay Lite सेटिंग्ज");
        mr.put("Equalizer & 3D", "इक्वलायझर आणि 3D");
        mr.put("EQUALIZER & 3D", "इक्वलायझर आणि 3D");
        mr.put("UI & Themes", "UI आणि थीम");
        mr.put("Video Playback", "व्हिडिओ प्लेबॅक");
        mr.put("Gestures & Controls", "जेश्चर आणि नियंत्रणे");
        mr.put("Library", "लायब्ररी");
        mr.put("Storage & Battery", "स्टोरेज आणि बॅटरी");
        mr.put("Live IPTV (M3U)", "लाइव्ह IPTV (M3U)");
        mr.put("App Updates (GitHub)", "अ‍ॅप अपडेट्स (GitHub)");
        mr.put("SOUND LAB", "साउंड लॅब");
        mr.put("UI & THEMES", "UI आणि थीम");
        mr.put("VIDEO PLAYBACK", "व्हिडिओ प्लेबॅक");
        mr.put("GESTURES & CONTROLS", "जेश्चर आणि नियंत्रणे");
        mr.put("LIBRARY", "लायब्ररी");
        mr.put("STORAGE & BATTERY", "स्टोरेज आणि बॅटरी");
        mr.put("LIVE IPTV (INDIA & CUSTOM M3U)", "लाइव्ह IPTV (भारत व M3U)");
        mr.put("APP UPDATES (GITHUB)", "अ‍ॅप अपडेट्स (GITHUB)");
        mr.put("🌐 App Language", "🌐 अ‍ॅपची भाषा");
        mr.put("App Language", "अ‍ॅपची भाषा");
        mr.put("Language & Appearance", "भाषा आणि स्वरूप");
        mr.put("Choose display language for menus, tabs & player controls", "मेनू, टॅब आणि प्लेयरची भाषा निवडा");
        mr.put("Recent", "अलीकडील");
        mr.put("Folders", "फोल्डर्स");
        mr.put("Music", "संगीत");
        mr.put("Playlists", "प्लेलिस्ट");
        mr.put("IPTV", "IPTV");
        mr.put("All", "सर्व");
        mr.put("Radio", "रेडिओ");
        mr.put("☑ Select", "☑ निवडा");
        mr.put("Select All", "सर्व निवडा");
        mr.put("Delete", "हटवा");
        mr.put("Cancel", "रद्द करा");
        mr.put("📡 Buffering…", "📡 बफरिंग…");
        mr.put("Search videos, music, or folders…", "व्हिडिओ, संगीत किंवा फोल्डर शोधा…");
        mr.put("Search channels or groups…", "चॅनेल किंवा श्रेणी शोधा…");
        mr.put("All Recent", "सर्व अलीकडील");
        mr.put("Downloads", "डाउनलोड");
        mr.put("Today", "आज");
        mr.put("🗑 Delete", "🗑 हटवा");
        mr.put("Language updated", "भाषा बदलली आहे");
        DICTS.put("mr", mr);

        // ---- தமிழ் (Tamil) ----
        Map<String, String> ta = new HashMap<>();
        ta.put("iPlay Lite Settings", "iPlay Lite அமைப்புகள்");
        ta.put("Equalizer & 3D", "ஈக்வலைசர் & 3D");
        ta.put("EQUALIZER & 3D", "ஈக்வலைசர் & 3D");
        ta.put("UI & Themes", "UI & தீம்கள்");
        ta.put("Video Playback", "வீடியோ இயக்கம்");
        ta.put("Gestures & Controls", "சைகைகள் & கட்டுப்பாடுகள்");
        ta.put("Library", "நூலகம்");
        ta.put("Storage & Battery", "சேமிப்பு & பேட்டரி");
        ta.put("Live IPTV (M3U)", "நேரலை IPTV (M3U)");
        ta.put("App Updates (GitHub)", "செயலி புதுப்பிப்புகள் (GitHub)");
        ta.put("SOUND LAB", "சவுண்ட் லேப்");
        ta.put("UI & THEMES", "UI & தீம்கள்");
        ta.put("VIDEO PLAYBACK", "வீடியோ இயக்கம்");
        ta.put("GESTURES & CONTROLS", "சைகைகள் & கட்டுப்பாடுகள்");
        ta.put("LIBRARY", "நூலகம்");
        ta.put("STORAGE & BATTERY", "சேமிப்பு & பேட்டரி");
        ta.put("LIVE IPTV (INDIA & CUSTOM M3U)", "நேரலை IPTV (இந்தியா & M3U)");
        ta.put("APP UPDATES (GITHUB)", "செயலி புதுப்பிப்புகள் (GITHUB)");
        ta.put("🌐 App Language", "🌐 செயலியின் மொழி");
        ta.put("App Language", "செயலியின் மொழி");
        ta.put("Language & Appearance", "மொழி & தோற்றம்");
        ta.put("Choose display language for menus, tabs & player controls", "மெனு, தாவல்கள் & பிளேயர் மொழியைத் தேர்வுசெய்யவும்");
        ta.put("Recent", "சமீபத்திய");
        ta.put("Folders", "கோப்புறைகள்");
        ta.put("Music", "இசை");
        ta.put("Playlists", "பட்டியல்கள்");
        ta.put("IPTV", "IPTV");
        ta.put("All", "அனைத்தும்");
        ta.put("Radio", "வானொலி");
        ta.put("☑ Select", "☑ தேர்வு");
        ta.put("Select All", "அனைத்தையும் தேர்வு");
        ta.put("Delete", "நீக்கு");
        ta.put("Cancel", "ரத்து");
        ta.put("📡 Buffering…", "📡 பஃபரிங்…");
        ta.put("Search videos, music, or folders…", "வீடியோ, இசை, கோப்புறைகளைத் தேடு…");
        ta.put("Search channels or groups…", "சேனல்கள் அல்லது குழுக்களைத் தேடு…");
        ta.put("All Recent", "அனைத்தும்");
        ta.put("Downloads", "பதிவிறக்கங்கள்");
        ta.put("Today", "இன்று");
        ta.put("🗑 Delete", "🗑 நீக்கு");
        ta.put("Language updated", "மொழி மாற்றப்பட்டது");
        DICTS.put("ta", ta);

        // ---- తెలుగు (Telugu) ----
        Map<String, String> te = new HashMap<>();
        te.put("iPlay Lite Settings", "iPlay Lite సెట్టింగ్స్");
        te.put("Equalizer & 3D", "ఈక్వలైజర్ & 3D");
        te.put("EQUALIZER & 3D", "ఈక్వలైజర్ & 3D");
        te.put("UI & Themes", "UI & థీమ్స్");
        te.put("Video Playback", "వీడియో ప్లేబ్యాక్");
        te.put("Gestures & Controls", "సంజ్ఞలు & నియంత్రణలు");
        te.put("Library", "లైబ్రరీ");
        te.put("Storage & Battery", "నిల్వ & బ్యాటరీ");
        te.put("Live IPTV (M3U)", "లైవ్ IPTV (M3U)");
        te.put("App Updates (GitHub)", "యాప్ అప్‌డేట్స్ (GitHub)");
        te.put("SOUND LAB", "సౌండ్ ల్యాబ్");
        te.put("UI & THEMES", "UI & థీమ్స్");
        te.put("VIDEO PLAYBACK", "వీడియో ప్లేబ్యాక్");
        te.put("GESTURES & CONTROLS", "సంజ్ఞలు & నియంత్రణలు");
        te.put("LIBRARY", "లైబ్రరీ");
        te.put("STORAGE & BATTERY", "నిల్వ & బ్యాటరీ");
        te.put("LIVE IPTV (INDIA & CUSTOM M3U)", "లైవ్ IPTV (ఇండియా & M3U)");
        te.put("APP UPDATES (GITHUB)", "యాప్ అప్‌డేట్స్ (GITHUB)");
        te.put("🌐 App Language", "🌐 యాప్ భాష");
        te.put("App Language", "యాప్ భాష");
        te.put("Language & Appearance", "భాష & రూపం");
        te.put("Choose display language for menus, tabs & player controls", "మెనూలు, ట్యాబ్‌లు & ప్లేయర్ భాషను ఎంచుకోండి");
        te.put("Recent", "ఇటీవలి");
        te.put("Folders", "ఫోల్డర్లు");
        te.put("Music", "సంగీతం");
        te.put("Playlists", "ప్లేలిస్ట్‌లు");
        te.put("IPTV", "IPTV");
        te.put("All", "అన్నీ");
        te.put("Radio", "రేడియో");
        te.put("☑ Select", "☑ ఎంచుకోండి");
        te.put("Select All", "అన్నీ ఎంచుకోండి");
        te.put("Delete", "తొలగించు");
        te.put("Cancel", "రద్దు");
        te.put("📡 Buffering…", "📡 బఫరింగ్…");
        te.put("Search videos, music, or folders…", "వీడియోలు, పాటలు, ఫోల్డర్‌లను వెతకండి…");
        te.put("Search channels or groups…", "ఛానెల్స్ లేదా గ్రూపులను వెతకండి…");
        te.put("All Recent", "అన్నీ");
        te.put("Downloads", "డౌన్‌లోడ్‌లు");
        te.put("Today", "ఈరోజు");
        te.put("🗑 Delete", "🗑 తొలగించు");
        te.put("Language updated", "భాష మార్చబడింది");
        DICTS.put("te", te);

        // ---- Español (Spanish) ----
        Map<String, String> es = new HashMap<>();
        es.put("iPlay Lite Settings", "Ajustes de iPlay Lite");
        es.put("Equalizer & 3D", "Ecualizador y 3D");
        es.put("EQUALIZER & 3D", "ECUALIZADOR Y 3D");
        es.put("UI & Themes", "Interfaz y Temas");
        es.put("Video Playback", "Reproducción de Video");
        es.put("Gestures & Controls", "Gestos y Controles");
        es.put("Library", "Biblioteca");
        es.put("Storage & Battery", "Almacenamiento y Batería");
        es.put("Live IPTV (M3U)", "IPTV en Vivo (M3U)");
        es.put("App Updates (GitHub)", "Actualizaciones (GitHub)");
        es.put("SOUND LAB", "LABORATORIO DE SONIDO");
        es.put("UI & THEMES", "INTERFAZ Y TEMAS");
        es.put("VIDEO PLAYBACK", "REPRODUCCIÓN DE VIDEO");
        es.put("GESTURES & CONTROLS", "GESTOS Y CONTROLES");
        es.put("LIBRARY", "BIBLIOTECA");
        es.put("STORAGE & BATTERY", "ALMACENAMIENTO Y BATERÍA");
        es.put("LIVE IPTV (INDIA & CUSTOM M3U)", "IPTV EN VIVO (M3U)");
        es.put("APP UPDATES (GITHUB)", "ACTUALIZACIONES (GITHUB)");
        es.put("🌐 App Language", "🌐 Idioma de la App");
        es.put("App Language", "Idioma de la App");
        es.put("Language & Appearance", "Idioma y Apariencia");
        es.put("Choose display language for menus, tabs & player controls", "Elige el idioma para menús, pestañas y reproductor");
        es.put("Recent", "Recientes");
        es.put("Folders", "Carpetas");
        es.put("Music", "Música");
        es.put("Playlists", "Listas");
        es.put("IPTV", "IPTV");
        es.put("All", "Todo");
        es.put("Radio", "Radio");
        es.put("☑ Select", "☑ Seleccionar");
        es.put("Select All", "Todo");
        es.put("Delete", "Eliminar");
        es.put("Cancel", "Cancelar");
        es.put("📡 Buffering…", "📡 Cargando…");
        es.put("Search videos, music, or folders…", "Buscar videos, música o carpetas…");
        es.put("Search channels or groups…", "Buscar canales o grupos…");
        es.put("All Recent", "Recientes");
        es.put("Downloads", "Descargas");
        es.put("Today", "Hoy");
        es.put("🗑 Delete", "🗑 Eliminar");
        es.put("Language updated", "Idioma actualizado");
        DICTS.put("es", es);

        // ---- العربية (Arabic) ----
        Map<String, String> ar = new HashMap<>();
        ar.put("iPlay Lite Settings", "إعدادات iPlay Lite");
        ar.put("Equalizer & 3D", "المعادل والصوت ثلاثي الأبعاد");
        ar.put("EQUALIZER & 3D", "المعادل والصوت 3D");
        ar.put("UI & Themes", "الواجهة والسمات");
        ar.put("Video Playback", "تشغيل الفيديو");
        ar.put("Gestures & Controls", "الإيماءات والتحكم");
        ar.put("Library", "المكتبة");
        ar.put("Storage & Battery", "التخزين والبطارية");
        ar.put("Live IPTV (M3U)", "IPTV المباشر (M3U)");
        ar.put("App Updates (GitHub)", "تحديثات التطبيق (GitHub)");
        ar.put("SOUND LAB", "مختبر الصوت");
        ar.put("UI & THEMES", "الواجهة والسمات");
        ar.put("VIDEO PLAYBACK", "تشغيل الفيديو");
        ar.put("GESTURES & CONTROLS", "الإيماءات والتحكم");
        ar.put("LIBRARY", "المكتبة");
        ar.put("STORAGE & BATTERY", "التخزين والبطارية");
        ar.put("LIVE IPTV (INDIA & CUSTOM M3U)", "IPTV المباشر (M3U)");
        ar.put("APP UPDATES (GITHUB)", "تحديثات التطبيق (GITHUB)");
        ar.put("🌐 App Language", "🌐 لغة التطبيق");
        ar.put("App Language", "لغة التطبيق");
        ar.put("Language & Appearance", "اللغة والمظهر");
        ar.put("Choose display language for menus, tabs & player controls", "اختر لغة القوائم وعناصر التحكم والمشغل");
        ar.put("Recent", "الأحدث");
        ar.put("Folders", "المجلدات");
        ar.put("Music", "الموسيقى");
        ar.put("Playlists", "القوائم");
        ar.put("IPTV", "IPTV");
        ar.put("All", "الكل");
        ar.put("Radio", "الراديو");
        ar.put("☑ Select", "☑ تحديد");
        ar.put("Select All", "تحديد الكل");
        ar.put("Delete", "حذف");
        ar.put("Cancel", "إلغاء");
        ar.put("📡 Buffering…", "📡 جاري التحميل…");
        ar.put("Search videos, music, or folders…", "ابحث عن الفيديوهات أو الموسيقى…");
        ar.put("Search channels or groups…", "ابحث عن القنوات أو الفئات…");
        ar.put("All Recent", "الأحدث");
        ar.put("Downloads", "التنزيلات");
        ar.put("Today", "اليوم");
        ar.put("🗑 Delete", "🗑 حذف");
        ar.put("Language updated", "تم تحديث اللغة");
        DICTS.put("ar", ar);
    }

    private AppLang() {}

    public static void applyLocale(Context ctx) {
        if (ctx == null) return;
        String code = new SettingsStore(ctx).getAppLanguage();
        Locale locale = new Locale(code);
        Locale.setDefault(locale);
        try {
            Resources res = ctx.getResources();
            Configuration cfg = new Configuration(res.getConfiguration());
            cfg.setLocale(locale);
            res.updateConfiguration(cfg, res.getDisplayMetrics());
        } catch (Throwable ignored) {}
    }

    public static String tr(Context ctx, String text) {
        if (ctx == null || text == null || text.isEmpty()) return text;
        String code = new SettingsStore(ctx).getAppLanguage();
        if ("en".equals(code)) return text;
        Map<String, String> map = DICTS.get(code);
        if (map == null) return text;

        String exact = map.get(text);
        if (exact != null) return exact;

        if ("hi".equals(code)) {
            if (text.startsWith("Current: ")) return "वर्तमान: " + text.substring(9);
            if (text.startsWith("Installed: ")) return "इंस्टॉल: " + text.substring(11);
            if (text.startsWith("📡 Connecting ")) return "📡 जुड़ रहा है " + text.substring(14);
            if (text.startsWith("✨ What's New in ")) return "✨ नया क्या है • " + text.substring(16);
        } else if ("es".equals(code)) {
            if (text.startsWith("Current: ")) return "Actual: " + text.substring(9);
            if (text.startsWith("Installed: ")) return "Instalada: " + text.substring(11);
            if (text.startsWith("📡 Connecting ")) return "📡 Conectando " + text.substring(14);
        } else if ("ar".equals(code)) {
            if (text.startsWith("Current: ")) return "الحالي: " + text.substring(9);
            if (text.startsWith("Installed: ")) return "المثبت: " + text.substring(11);
            if (text.startsWith("📡 Connecting ")) return "📡 جاري الاتصال " + text.substring(14);
        }
        return text;
    }

    public static void applyToViewTree(Context ctx, View v) {
        if (ctx == null || v == null) return;
        if ("en".equals(new SettingsStore(ctx).getAppLanguage())) return;
        if (v instanceof TextView) {
            TextView tv = (TextView) v;
            CharSequence cs = tv.getText();
            if (cs != null && cs.length() > 0) {
                String orig = cs.toString();
                String translated = tr(ctx, orig);
                if (!orig.equals(translated)) tv.setText(translated);
            }
            if (tv instanceof EditText) {
                CharSequence hint = tv.getHint();
                if (hint != null && hint.length() > 0) {
                    String h = hint.toString();
                    String th = tr(ctx, h);
                    if (!h.equals(th)) tv.setHint(th);
                }
            }
        }
        if (v instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) v;
            for (int i = 0; i < vg.getChildCount(); i++) {
                applyToViewTree(ctx, vg.getChildAt(i));
            }
        }
    }
}
