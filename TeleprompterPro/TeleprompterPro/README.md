# TelePrompter Pro

Ücretsiz, reklamsız, filigransız, çevrimdışı çalışan Android teleprompter uygulaması.
Kotlin + Jetpack Compose (Material 3, OLED siyah), CameraX, Room, DataStore.

## APK'yı GitHub ile üretme (Android Studio gerekmez)

1. Bu klasörü bir GitHub deposuna yükle (`main` dalına).
2. Depoda **Actions → Build APK** iş akışı kendiliğinden çalışır (ya da **Run workflow** ile elle başlat).
3. Bitince çalışma sayfasının altındaki **Artifacts** bölümünden `TeleprompterPro-debug-apk` veya
   `TeleprompterPro-release-apk` dosyasını indir, zip'ten çıkan `.apk`'yı telefona kur.
   (Release APK debug anahtarıyla imzalıdır; doğrudan kurulabilir, Play Store için uygun değildir.)
4. İsteğe bağlı: `v1.0` gibi bir etiket (tag) gönderirsen APK ayrıca GitHub Release olarak yayımlanır.

## Özellikler

- Dahili kamera: ön/arka, dikey 9:16 / yatay 16:9, en yüksek çözünürlük (4K → 1080p → 720p), 30/60 FPS,
  3-2-1 geri sayım, duraklat/devam, grid, göz hizası işareti, `Movies/Teleprompter` altına filigransız MediaStore kaydı.
- Kayan pencere: diğer uygulamaların üzerinde sürüklenir, köşeden boyutlandırılır, şeffaflığı ayarlanır.
- Sabit hız (canlı WPM) ve ses kontrollü kaydırma (tr-TR / en-US).
- Yazı boyutu, satır aralığı, renkler, opaklık, kenar boşluğu, yatay/dikey ayna.
- Ses tuşları, Bluetooth klavye ve sunum kumandası desteği.
- Sınırsız metin, klasörler, arama, kelime sayısı ve tahmini süre, .txt içe aktarma, panodan yapıştırma.

## Bilinen sınırlar

- Ses kontrollü kaydırma Android'in `SpeechRecognizer` servisini kullanır. Bazı cihazlarda kamera kaydı
  mikrofonu kullanırken tanıyıcı ikinci bir mikrofon oturumu açamaz; o durumda sabit hız modunu kullan.
  Tanıma motoru çevrimdışı dil paketi yüklü değilse internet isteyebilir.
- Kayan pencere diğer uygulamaların üzerinde odak almadığı için ses tuşlarını yakalayamaz; kontrol düğmeleri pencerenin içindedir.
- Harici mikrofon (USB / Bluetooth) takılıysa Android sesi otomatik olarak ona yönlendirir; uygulamada ayrı seçici yoktur.
- 60 FPS ve 4K yalnızca cihaz destekliyorsa uygulanır; desteklenmiyorsa CameraX en yakın değere düşer.
- Metin başına yaklaşık 2 MB (yüz binlerce kelime) Room sınırı vardır.
