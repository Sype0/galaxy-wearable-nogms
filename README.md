# Galaxy Wearable NoGMS

LSPosed modülü. Galaxy Wearable'ın, saat eklentisinin (Galaxy Watch Manager) ve Wear OS Çin
uygulamasının gözünden Google Play Hizmetleri'ni (microG dahil) ve Play Store'u (microG FakeStore) gizler; böylece Galaxy Wearable,
Çin'deki telefonlarda yaptığı gibi Wear OS Çin uygulamasını kurar ve saat onun üzerinden eşleşir.
Ayrıca Galaxy Watch7'de kurulumu durduran bölge kontrolünü (`checkDeviceRegion`) kapatır.

Kapsam: `com.samsung.android.app.watchmanager`, `com.samsung.android.waterplugin`,
`com.samsung.accessory`, `com.google.android.wearable.app.cn`.

Analiz edilen sürümler: Galaxy Wearable 2.2.72.26092361, Galaxy Watch Manager 2.2.11.26071051.
Arka plan: microg/GmsCore issue #2843.

Telefon değiştirme ("yeni telefona aktar") akışı: Samsung'un `GoogleResetSetupStepManager`'ı Google SDK'sının
Çin modundaki ilk adımı (`ChinaPersistentServiceStep`) tanımaz ve ERROR_RESET verir. Modül, eklentide
`SetupWizardSetupStepManager.processUnknownSetupStep`'i yakalayıp bu adımı normal kurulumdaki gibi
`ChinaPersistentServiceStepKt.work` ile işletir.
