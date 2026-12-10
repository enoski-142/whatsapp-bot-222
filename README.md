# WhatsApp AI — Universal Self-Updating Multi-Agent OS (v6.0)

Yeh complete Android project hai jo Normal WhatsApp (`com.whatsapp`) aur WhatsApp Business (`com.whatsapp.w4b`) dono se real-time messages read karta hai, AI Commander chat se khud ko update karta hai, aur auto copy-paste karta hai.

## Is Project ki Saari Files (Complete Structure)
- `.github/workflows/build.yml` — GitHub Actions automatic APK builder
- `BUILD_WORKFLOW_COPY.yml` — Upar wali workflow file ki visible copy (agar phone/PC `.github` folder hide kare)
- `settings.gradle.kts`, `build.gradle.kts`, `gradle.properties` — Root Gradle config
- `gradle/wrapper/gradle-wrapper.properties` — Gradle 8.7 version config
- `app/build.gradle.kts` — App module build script (SDK 34, Kotlin 1.9.24)
- `app/src/main/AndroidManifest.xml` — Permissions, Services & 6 Dynamic Launcher Icons
- `app/src/main/res/xml/accessibility_service_config.xml` — Accessibility screen reader config
- `app/src/main/res/drawable/ic_launcher_*.xml` — 6 Dynamic Home Screen App Icons
- `app/src/main/java/com/bot/whatsapp/AgentModels.kt` — Data models (Agents, Rules, Memory, UI Buttons, Chat)
- `app/src/main/java/com/bot/whatsapp/ImageUtils.kt` — Gallery Logo, Wallpaper, Bubble Photo & Icon Switcher
- `app/src/main/java/com/bot/whatsapp/BotConfig.kt` — Dynamic storage & live state manager
- `app/src/main/java/com/bot/whatsapp/AiBrainClient.kt` — Gemini & OpenAI REST API engine
- `app/src/main/java/com/bot/whatsapp/ChatCommanderEngine.kt` — Natural language chat command executor
- `app/src/main/java/com/bot/whatsapp/AgentSwarmEngine.kt` — Parallel Multi-Agent Swarm + Developer Agent + Self-Trainer
- `app/src/main/java/com/bot/whatsapp/BotServices.kt` — Foreground Service, Notification Reader, Accessibility Auto-Paste & Floating Bubble
- `app/src/main/java/com/bot/whatsapp/MainActivity.kt` — Gemini-style Chat UI & Universal Control Panel
