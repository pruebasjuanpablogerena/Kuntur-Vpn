package com.kuntur.core.dns

/** Grupo de dominios publicitarios (portado de AdBlockFilm). Se bloquea el dominio y sus subdominios. */
class DomainGroup(
    val id: String,
    val title: String,
    val defaultOn: Boolean,
    val domains: Set<String>,
)

object Blocklists {
    val GROUPS: List<DomainGroup> = listOf(
        DomainGroup("levelplay_ctl", "LevelPlay: control del SDK (déjalo sin marcar)", false,
            setOf("mediation.unity3d.com")),
        DomainGroup("ironsource", "ironSource (anuncios propios)", true,
            setOf("supersonicads.com", "supersonic.com", "ironsrc.com", "ironsrc.mobi",
                "ironsource.mobi", "ironsource.com",
                // detectados en Film Plus: CDN de anuncios y analítica de ironSource
                "ssacdn.com", "ironbeast.io")),
        DomainGroup("unity", "Unity Ads", true,
            setOf("unityads.unity3d.com", "ads.unity3d.com",
                // detectados en Film Plus: visor de anuncios y creatividades de Unity
                "iads.unity3d.com", "unity3dusercontent.com")),
        DomainGroup("pangle", "Pangle (ByteDance)", true,
            setOf("pangle.io", "pangleglobal.com", "byteoversea.com", "ibytedtos.com",
                "pglstatp-toutiao.com", "i18n-pglstatp.com")),
        DomainGroup("mintegral", "Mintegral", true,
            setOf("mintegral.com", "mintegral.net", "mtgglobals.com", "rayjump.com")),
        DomainGroup("applovin", "AppLovin", true,
            setOf("applovin.com", "applvn.com")),
        DomainGroup("vungle", "Vungle / Liftoff", true,
            setOf("vungle.com", "liftoff.io", "liftoff-creatives.io")),
        DomainGroup("others", "Fyber, Pubnative, Smaato, Yandex, StartApp y otras", true,
            setOf("pubnative.net", "inner-active.mobi", "inner-active.com", "fyber.com",
                "smaato.net", "smaato.com", "yandexadexchange.net", "adfox.yandex.ru",
                "startappservice.com", "startappexchange.com", "startapp.com",
                "chartboost.com", "adcolony.com", "inmobi.com", "tapjoy.com", "moloco.com")),
        DomainGroup("google", "Google Ads", true,
            setOf("googlesyndication.com", "googleadservices.com", "doubleclick.net",
                "admob.com", "adservice.google.com", "adtrafficquality.google",
                // miniaturas de productos de los anuncios de compras de Google
                "encrypted-tbn0.gstatic.com", "encrypted-tbn1.gstatic.com",
                "encrypted-tbn2.gstatic.com", "encrypted-tbn3.gstatic.com")),
        DomainGroup("amazon", "Amazon Ads / APS", true,
            setOf("amazon-adsystem.com")),
        DomainGroup("extras", "Extras para apps de radio: IMA de Google, AppLovin/Pangle regionales, analítica TikTok", true,
            setOf("imasdk.googleapis.com", "mobileads.google.com", "admob-gmats.uc.r.appspot.com",
                "applov.in", "appl.vn", "axon.ai", "2mdn.net", "googletagservices.com",
                "tiktokpangle.us", "tiktokpangle-b.us", "tiktokpangle-cdn-us.com", "tiktokv.us",
                "analytics.tiktok.com", "analytics.us.tiktok.com")),
        DomainGroup("web", "Anuncios web (WebView de sitios de streaming)", true,
            setOf("popads.net", "popcash.net", "propellerads.com", "exoclick.com",
                "adsterra.com", "juicyads.com", "trafficjunky.net", "clickadu.com"))
    )
}
