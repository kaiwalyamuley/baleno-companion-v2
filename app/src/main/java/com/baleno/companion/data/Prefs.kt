package com.baleno.companion.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.updateAndGet

data class Settings(
    val speedLimitKmh: Int = 80,
    val fuelPricePerL: Double = 105.0,
    val defaultKmpl: Double = 18.0,
    val breakReminderMin: Int = 120,
    val autoStart: Boolean = true,
    /** Odometer = odoBaseKm + (gpsTotalM - gpsAtBaseM) / 1000. Re-based whenever you enter a real reading. */
    val odoBaseKm: Double = 0.0,
    val gpsAtBaseM: Double = 0.0,
    val gpsTotalM: Double = 0.0,
    val seeded: Boolean = false,
    /** ARGB body colour for the car illustration (default: a Nexa-style blue). */
    val carColor: Long = 0xFF1F4BA5,
    val useCarPhoto: Boolean = false,
    val welcomeAnimation: Boolean = true,
    val driverName: String = "",
    val homeAddress: String = "",
    val workAddress: String = "",
    val welcomeSound: Boolean = true,
    val welcomeVoice: Boolean = true,
    /** "auto" (sunrise/sunset), "day" or "night". */
    val themeMode: String = "auto",
    /** "minimal" or "detailed" Home dashboard. */
    val dashboardStyle: String = "minimal",
    /** Preferred music app package for search / quick picks ("" = first installed). */
    val musicApp: String = "",
    /** Recent music searches, newest first, newline-separated. */
    val recentMusic: String = "",
    /** Come back to the dashboard a few seconds after starting music in another app. */
    val musicReturn: Boolean = true,
    /** "modern" (rolling digits) or "flip" (split-flap). */
    val clockStyle: String = "modern",
    /** Colour theme id (see Themes). */
    val colorTheme: String = "noir",
    /** Dashboard font style id (see DashFonts). */
    val fontStyle: String = "v2",
    /** Look up missing album art online (song + artist sent to Apple's public iTunes search). */
    val onlineArt: Boolean = true,
    /** Map tab: "auto" (Google SDK if a key is built in, else OpenStreetMap), "osm" or "web" (Google Maps website). */
    val mapEngine: String = "auto",
    /** Speed-adaptive media volume: "off", "low", "medium" or "high". */
    val speedVolume: String = "medium",
    /** Chime + banner for speed cameras and speed breakers ahead (OpenStreetMap data). */
    val roadAlerts: Boolean = true,
    /** Soft tone on harsh braking / acceleration. */
    val harshAlerts: Boolean = true,
    /** Extra chime above 100 km/h. */
    val hundredChime: Boolean = true,
    /** Gentle chime 5 km/h before the speed limit. */
    val nearLimitChime: Boolean = true,
    /** Chime style: soft, classic or sport. */
    val chimeStyle: String = "classic",
    /** Chime loudness 0..1. */
    val chimeVolume: Double = 0.8,
    /** Night ride lights up briefly for turns, calls and cameras. */
    val nightRideWake: Boolean = true,
    /** Red night mode: off, highway (70+ after dark), night (always after dark), smart (night, tunnels, headlights). */
    val redMode: String = "off",
    /** Simplified, large-button Home above 20 km/h. */
    val drivingMode: Boolean = true,
    /** Weather on the Home dashboard (Open-Meteo, location rounded to ~1 km). */
    val weather: Boolean = true,
    /** Where the car was last parked (NaN = unknown). */
    val parkLat: Double = Double.NaN,
    val parkLon: Double = Double.NaN,
    val parkTime: Long = 0L,
    /** BMW-style drive mode: "comfort", "sport" or "eco". */
    val driveMode: String = "comfort",
    /** Background glow: "drive" (follows driving style), "music" (pulses with music) or "theme". */
    val ambientMode: String = "drive",
    /** High-contrast night palette after dark. */
    val nightVision: Boolean = false,
    /** Sound profile: "flat", "bass", "vocal", "concert", "night". */
    val soundProfile: String = "flat",
    val serviceCentrePhone: String = "",
    val ecoTips: Boolean = true,
    val arrivalAssist: Boolean = true,
    val goodbyeCard: Boolean = true,
    /** Screen while driving (driving mode): "cockpit" (virtual cockpit) or "buttons" (big buttons). */
    val drivingView: String = "cockpit",
    // ── v2: Phone Link ──
    /** Receive notifications from the Android companion app over Bluetooth. */
    val phoneLink: Boolean = true,
    /** Receive iPhone notifications via ANCS (Bluetooth LE). */
    val iphoneLink: Boolean = true,
    /** Read new messages aloud while driving. */
    val phoneReadAloud: Boolean = true,
    /** Show only the sender while driving, not the message text. */
    val phoneHideText: Boolean = false,
    /** While driving, show only calls (do not disturb for messages). */
    val phoneCallsOnly: Boolean = false,
    /** Quick reply text. */
    val quickReply: String = "Driving right now, will call you soon.",
    // ── v2.1 ──
    /** Dimmed clock screensaver after 2 minutes parked without a touch. */
    val screensaver: Boolean = true,
    /** Ambient glow follows time and weather (sunset amber, rain blue, late-night deep black). */
    val moodTheme: Boolean = true,
    /** Say "You have 3 unread messages…" when a drive starts. */
    val driveSummary: Boolean = true,
    /** Driver profiles as JSON (see util/Profiles) and the active one's name. */
    val profilesJson: String = "",
    val activeProfile: String = "",
    /** Ask "Who's driving?" after the welcome when there are 2+ profiles. */
    val askDriver: Boolean = true,
    // ── v2.2 ──
    val lyrics: Boolean = true,
    /** One-tap music suggestion when a drive starts (commute / calm / highway). */
    val smartMusic: Boolean = true,
    /** Use the road's speed limit from OpenStreetMap when known. */
    val roadLimits: Boolean = true,
    /** Fuel tank size for the range estimate (Baleno: 37 L). */
    val tankLitres: Double = 37.0,
    /** Dim the screen automatically after sunset. */
    val autoDim: Boolean = true,
    /** Red-tinted night mode on highways (above 70 km/h after dark). */
    val redNight: Boolean = false,
    /** Home widgets: order and hidden ids (comma-separated), and how many fit in view (2 or 3). */
    val widgetOrder: String = "",
    val widgetsHidden: String = "",
    val widgetsInView: Int = 3,
    // ── v2.3 ──
    /** Start music by itself once per drive above 20 km/h (default app: YouTube Music). */
    val autoMusic: Boolean = true,
    /** Volume for auto-started music, as a fraction of max (low by default). */
    val autoMusicVolume: Double = 0.3,
    /** Interface size: "auto" (fills the screen, e.g. a 9-inch unit) or "compact" (90%). */
    val uiScale: String = "auto",
    /** Welcome sound + animation when driving off after 30+ minutes parked (units that never sleep). */
    val welcomeOnDrive: Boolean = true,
    /** Speed volume method: "auto", "system" (Android volume) or "boost" (digital gain, for head units whose amplifier controls loudness). */
    val speedVolumeMethod: String = "auto",
)

/** v2 has no drive modes: speed volume is simply your setting. */
val Settings.effectiveSpeedVolume: String get() = speedVolume

/** v2 has no drive modes: one harsh-event sensitivity. */
@Suppress("unused")
val Settings.harshFactor: Double get() = 1.0

class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(load())

    val settings: StateFlow<Settings> = state
    val current: Settings get() = state.value

    @Synchronized
    fun update(block: (Settings) -> Settings) {
        save(state.updateAndGet(block))
    }

    private fun load(): Settings {
        val d = Settings()
        // First start of v2 over v0.1.x: switch to the new look once; data and other settings stay.
        if (sp.getInt("uiVersion", 1) < 2) {
            sp.edit()
                .putString("colorTheme", d.colorTheme)
                .putString("fontStyle", d.fontStyle)
                .putString("driveMode", "comfort")
                .putInt("uiVersion", 2)
                .apply()
        }
        return Settings(
            speedLimitKmh = sp.getInt("speedLimitKmh", d.speedLimitKmh),
            fuelPricePerL = sp.getDouble("fuelPricePerL", d.fuelPricePerL),
            defaultKmpl = sp.getDouble("defaultKmpl", d.defaultKmpl),
            breakReminderMin = sp.getInt("breakReminderMin", d.breakReminderMin),
            autoStart = sp.getBoolean("autoStart", d.autoStart),
            odoBaseKm = sp.getDouble("odoBaseKm", d.odoBaseKm),
            gpsAtBaseM = sp.getDouble("gpsAtBaseM", d.gpsAtBaseM),
            gpsTotalM = sp.getDouble("gpsTotalM", d.gpsTotalM),
            seeded = sp.getBoolean("seeded", d.seeded),
            carColor = sp.getLong("carColor", d.carColor),
            useCarPhoto = sp.getBoolean("useCarPhoto", d.useCarPhoto),
            welcomeAnimation = sp.getBoolean("welcomeAnimation", d.welcomeAnimation),
            driverName = sp.getString("driverName", d.driverName) ?: "",
            homeAddress = sp.getString("homeAddress", d.homeAddress) ?: "",
            workAddress = sp.getString("workAddress", d.workAddress) ?: "",
            welcomeSound = sp.getBoolean("welcomeSound", d.welcomeSound),
            welcomeVoice = sp.getBoolean("welcomeVoice", d.welcomeVoice),
            themeMode = sp.getString("themeMode", d.themeMode) ?: d.themeMode,
            dashboardStyle = sp.getString("dashboardStyle", d.dashboardStyle) ?: d.dashboardStyle,
            musicApp = sp.getString("musicApp", d.musicApp) ?: "",
            recentMusic = sp.getString("recentMusic", d.recentMusic) ?: "",
            musicReturn = sp.getBoolean("musicReturn", d.musicReturn),
            clockStyle = sp.getString("clockStyle", d.clockStyle) ?: d.clockStyle,
            colorTheme = sp.getString("colorTheme", d.colorTheme) ?: d.colorTheme,
            fontStyle = sp.getString("fontStyle", d.fontStyle) ?: d.fontStyle,
            onlineArt = sp.getBoolean("onlineArt", d.onlineArt),
            mapEngine = sp.getString("mapEngine", d.mapEngine) ?: d.mapEngine,
            speedVolume = sp.getString("speedVolume", d.speedVolume) ?: d.speedVolume,
            roadAlerts = sp.getBoolean("roadAlerts", d.roadAlerts),
            harshAlerts = sp.getBoolean("harshAlerts", d.harshAlerts),
            hundredChime = sp.getBoolean("hundredChime", d.hundredChime),
            nearLimitChime = sp.getBoolean("nearLimitChime", d.nearLimitChime),
            chimeStyle = sp.getString("chimeStyle", d.chimeStyle) ?: d.chimeStyle,
            chimeVolume = sp.getDouble("chimeVolume", d.chimeVolume),
            nightRideWake = sp.getBoolean("nightRideWake", d.nightRideWake),
            redMode = sp.getString("redMode", null) ?: if (sp.getBoolean("redNight", false)) "highway" else "off",
            drivingMode = sp.getBoolean("drivingMode", d.drivingMode),
            weather = sp.getBoolean("weather", d.weather),
            parkLat = sp.getDouble("parkLat", d.parkLat),
            parkLon = sp.getDouble("parkLon", d.parkLon),
            parkTime = sp.getLong("parkTime", d.parkTime),
            driveMode = "comfort",   // v2: drive modes removed
            ambientMode = sp.getString("ambientMode", d.ambientMode) ?: d.ambientMode,
            nightVision = sp.getBoolean("nightVision", d.nightVision),
            soundProfile = sp.getString("soundProfile", d.soundProfile) ?: d.soundProfile,
            serviceCentrePhone = sp.getString("serviceCentrePhone", d.serviceCentrePhone) ?: "",
            ecoTips = sp.getBoolean("ecoTips", d.ecoTips),
            arrivalAssist = sp.getBoolean("arrivalAssist", d.arrivalAssist),
            goodbyeCard = sp.getBoolean("goodbyeCard", d.goodbyeCard),
            drivingView = sp.getString("drivingView", d.drivingView) ?: d.drivingView,
            phoneLink = sp.getBoolean("phoneLink", d.phoneLink),
            iphoneLink = sp.getBoolean("iphoneLink", d.iphoneLink),
            phoneReadAloud = sp.getBoolean("phoneReadAloud", d.phoneReadAloud),
            phoneHideText = sp.getBoolean("phoneHideText", d.phoneHideText),
            phoneCallsOnly = sp.getBoolean("phoneCallsOnly", d.phoneCallsOnly),
            quickReply = sp.getString("quickReply", d.quickReply) ?: d.quickReply,
            screensaver = sp.getBoolean("screensaver", d.screensaver),
            moodTheme = sp.getBoolean("moodTheme", d.moodTheme),
            driveSummary = sp.getBoolean("driveSummary", d.driveSummary),
            profilesJson = sp.getString("profilesJson", d.profilesJson) ?: "",
            activeProfile = sp.getString("activeProfile", d.activeProfile) ?: "",
            askDriver = sp.getBoolean("askDriver", d.askDriver),
            lyrics = sp.getBoolean("lyrics", d.lyrics),
            smartMusic = sp.getBoolean("smartMusic", d.smartMusic),
            roadLimits = sp.getBoolean("roadLimits", d.roadLimits),
            tankLitres = sp.getDouble("tankLitres", d.tankLitres),
            autoDim = sp.getBoolean("autoDim", d.autoDim),
            redNight = sp.getBoolean("redNight", d.redNight),
            widgetOrder = sp.getString("widgetOrder", d.widgetOrder) ?: "",
            widgetsHidden = sp.getString("widgetsHidden", d.widgetsHidden) ?: "",
            widgetsInView = sp.getInt("widgetsInView", d.widgetsInView),
            autoMusic = sp.getBoolean("autoMusic", d.autoMusic),
            autoMusicVolume = sp.getDouble("autoMusicVolume", d.autoMusicVolume),
            uiScale = sp.getString("uiScale", d.uiScale) ?: d.uiScale,
            welcomeOnDrive = sp.getBoolean("welcomeOnDrive", d.welcomeOnDrive),
            speedVolumeMethod = sp.getString("speedVolumeMethod", d.speedVolumeMethod) ?: d.speedVolumeMethod,
        )
    }

    private fun save(s: Settings) {
        sp.edit()
            .putInt("speedLimitKmh", s.speedLimitKmh)
            .putString("fuelPricePerL", s.fuelPricePerL.toString())
            .putString("defaultKmpl", s.defaultKmpl.toString())
            .putInt("breakReminderMin", s.breakReminderMin)
            .putBoolean("autoStart", s.autoStart)
            .putString("odoBaseKm", s.odoBaseKm.toString())
            .putString("gpsAtBaseM", s.gpsAtBaseM.toString())
            .putString("gpsTotalM", s.gpsTotalM.toString())
            .putBoolean("seeded", s.seeded)
            .putLong("carColor", s.carColor)
            .putBoolean("useCarPhoto", s.useCarPhoto)
            .putBoolean("welcomeAnimation", s.welcomeAnimation)
            .putString("driverName", s.driverName)
            .putString("homeAddress", s.homeAddress)
            .putString("workAddress", s.workAddress)
            .putBoolean("welcomeSound", s.welcomeSound)
            .putBoolean("welcomeVoice", s.welcomeVoice)
            .putString("themeMode", s.themeMode)
            .putString("dashboardStyle", s.dashboardStyle)
            .putString("musicApp", s.musicApp)
            .putString("recentMusic", s.recentMusic)
            .putBoolean("musicReturn", s.musicReturn)
            .putString("clockStyle", s.clockStyle)
            .putString("colorTheme", s.colorTheme)
            .putString("fontStyle", s.fontStyle)
            .putBoolean("onlineArt", s.onlineArt)
            .putString("mapEngine", s.mapEngine)
            .putString("speedVolume", s.speedVolume)
            .putBoolean("roadAlerts", s.roadAlerts)
            .putBoolean("harshAlerts", s.harshAlerts)
            .putBoolean("hundredChime", s.hundredChime)
            .putBoolean("nearLimitChime", s.nearLimitChime)
            .putString("chimeStyle", s.chimeStyle)
            .putString("chimeVolume", s.chimeVolume.toString())
            .putBoolean("nightRideWake", s.nightRideWake)
            .putString("redMode", s.redMode)
            .putBoolean("drivingMode", s.drivingMode)
            .putBoolean("weather", s.weather)
            .putString("parkLat", s.parkLat.toString())
            .putString("parkLon", s.parkLon.toString())
            .putLong("parkTime", s.parkTime)
            .putString("driveMode", s.driveMode)
            .putString("ambientMode", s.ambientMode)
            .putBoolean("nightVision", s.nightVision)
            .putString("soundProfile", s.soundProfile)
            .putString("serviceCentrePhone", s.serviceCentrePhone)
            .putBoolean("ecoTips", s.ecoTips)
            .putBoolean("arrivalAssist", s.arrivalAssist)
            .putBoolean("goodbyeCard", s.goodbyeCard)
            .putString("drivingView", s.drivingView)
            .putBoolean("phoneLink", s.phoneLink)
            .putBoolean("iphoneLink", s.iphoneLink)
            .putBoolean("phoneReadAloud", s.phoneReadAloud)
            .putBoolean("phoneHideText", s.phoneHideText)
            .putBoolean("phoneCallsOnly", s.phoneCallsOnly)
            .putString("quickReply", s.quickReply)
            .putBoolean("screensaver", s.screensaver)
            .putBoolean("moodTheme", s.moodTheme)
            .putBoolean("driveSummary", s.driveSummary)
            .putString("profilesJson", s.profilesJson)
            .putString("activeProfile", s.activeProfile)
            .putBoolean("askDriver", s.askDriver)
            .putBoolean("lyrics", s.lyrics)
            .putBoolean("smartMusic", s.smartMusic)
            .putBoolean("roadLimits", s.roadLimits)
            .putString("tankLitres", s.tankLitres.toString())
            .putBoolean("autoDim", s.autoDim)
            .putBoolean("redNight", s.redNight)
            .putString("widgetOrder", s.widgetOrder)
            .putString("widgetsHidden", s.widgetsHidden)
            .putInt("widgetsInView", s.widgetsInView)
            .putBoolean("autoMusic", s.autoMusic)
            .putString("autoMusicVolume", s.autoMusicVolume.toString())
            .putString("uiScale", s.uiScale)
            .putBoolean("welcomeOnDrive", s.welcomeOnDrive)
            .putString("speedVolumeMethod", s.speedVolumeMethod)
            .apply()
    }

    private fun android.content.SharedPreferences.getDouble(key: String, default: Double): Double =
        getString(key, null)?.toDoubleOrNull() ?: default
}
