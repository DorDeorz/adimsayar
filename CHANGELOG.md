# Sürüm geçmişi

Her sürümde nelerin eklendiği ve nelerin düzeltildiği, yeniden eskiye. Uygulamada da Ayarlar → Sürüm notları altında, seçilen dilde görülebilir. APK'lar: [Releases](https://github.com/DorDeorz/adimsayar/releases).

## 0.25.0

WearFit Pro saatleri (HK serisi, örneğin HK10 Pro Max / Pro+) doğrudan bağlanıyor (deneysel, HK10 Pro Max ile denendi). Saat kurulum ekranı yenilendi, birden çok saat kaydedilebiliyor. Veritabanı sürümü 9 (`band_hours.device`).

- Protokol Gadgetbridge'in MakibesHR3/WearFit koduna dayanıyor: Nordic UART tarzı servis (`6e400002` yazma, `6e400003` bildirim), anahtar ve eşleştirme yok. Saate yalnızca geçmiş isteği (`0x51`) gider; saat, ayar ve firmware komutu gönderilmez.
- Saatlik adımlar ve nabız örnekleri okunur; bugünün toplamı içinde bulunulan saate eklenir. Saat dakika kaydı vermediği için bu saatler bütünüyle saatten sayılır (`BandFile.hourlyOnly`): o saatte telefon adımı üstüne eklenmez.
- Saat her saatin başında günün birikmiş toplamını gönderiyor (HK10 Pro Max'te görüldü: 15 Aralık 13:00 = 491 … 23:00 = 7142, 16 Aralık 00:00 = 7142). Bir saatin adımı = sonraki değer − kendi değeri; 00:00 değeri bir önceki günü kapatır, o güne adım yazılmaz. Toplam düşerse yeniden başlamış sayılır. Her WearFit saati kendi küçük dosya kimliğiyle (`WearFitBand.fileId(adres)`, ilk sürümlerin ortak `1` kimliğindeki satırlar bir kez bu saate taşınır) yazılır ve her eşitleme yalnızca adım raporlarının kapsadığı saatleri silip yeniden yazar (`BandFile.replaceRange`); yarıda kesilen ya da yalnızca nabız getiren eşitleme eski saatlere dokunmaz; dün de yeniden okunur.
- İlk eşitlemede son 7 gün saatten yeniden okunur; bu başarılı olunca test sürümlerinin bıraktığı satırlar (gün başı dosya kimliğiyle, dosya gününden 2+ gün sonrası) bir kez silinir.
- Saatin arama kısmı ("… Call" adlı ikinci Bluetooth cihazı) listede gösterilmez; HK adları büyük/küçük harf ayırmadan tanınır.
- Kurulum ekranında anahtar adımı bu saatler için atlanabilir. Bağlantı açık tutulmaz; eşitleme her seferinde bağlanıp kopar.
- Tanılama: `adb logcat -s FitWrenBand:I` servis listesini ve raporları hex olarak yazar.
- İlk sürüm PR #22'deydi (0.10.1); güncel koda taşındı.
- Kurulum ekranı: üstte "Saatlerim" (kayıtlı saatler, "Bunu kullan", listeden çıkar), "Yeni saat ekle" (önce ara ve seç, elle adres "Gelişmiş" altında), sonra seçili saatin kartı. Anahtar bölümü yalnızca saat anahtar istiyorsa açılır ve ailesine göre (Xiaomi hesabı ya da Zepp) gösterilir; "Bağlan ve dene" başarılı olunca doğrudan bağlantı kendiliğinden açılır.
- Kayıtlı saatler `band_direct_saved` ayarında JSON olarak tutulur (adres, ad, aile, anahtar). Saat değişince eski saatin anahtarı listede kalır, yeni saatin kayıtlı anahtarı geri gelir. Anahtarsız bir saatten (HK) geçilirken eski kurulumdan kalan anahtar silinmez.
- `band_hours` tablosuna `device` sütunu eklendi (MIGRATION_8_9); her saat satırı onu gönderen saatin adıyla yazılır. Gün ekranında bileklik adımları saat adına göre ayrı ayrı görünür; eski satırlar "Önceki saat" olarak gösterilir.
- HK saatlerin pil raporu (`0x91`: şarj, yüzde) okunup pil kartına yazılır (HK10 Pro Max bu raporu göndermiyor: pil %74 iken bağlantıda 0x91 gelmedi, `20 80 05 03 31` ve `21 80 00` pil değil; sürüm notlarına yazılmadı).
- HK10 Pro Max'in saatlik raporları çözüldü: `51 12` = SpO2 (değer iki kez), `51 14` = tansiyon (büyük/küçük, mmHg), `51 11` = nabız. `51 0b` (25–58 arası tek değer, iki kez) henüz kullanılmıyor (stres ya da HRV). Uyku bu istekle gelmiyor.
- HK saatlere bildirim ve gelen arama: `72 [kaynak] 02 [metin]` (Gadgetbridge MakibesHR3), 20 baytlık parçalar, ikinci parçadan itibaren başta sıra numarası. Bildirimler açıkken `WearFitLive` saati sürekli bağlı tutar (autoConnect, kopunca 30 sn–10 dk aralıkla yeniden dener); eşitleme ve bildirimler açık bağlantıyı kullanır, bağlantı yoksa bir kez bağlanıp koparlar. Saatle aynı anda tek işlem konuşur (`BandDirect.withLink`). Metin ASCII'ye çevrilir (Türkçe harfler düz harf). Ayarlar → Bileklik bildirimleri HK'da uygulama bildirimleri, aramalar, hatırlatmalar ve sessiz saatleri gösterir.
- `band_samples` tablosuna `systolic` ve `diastolic` sütunları eklendi (MIGRATION_9_10, veritabanı v10). Sağlık sayfasında günlük ortalama tansiyon kartı.

## 0.24.0

Telefon ve bileklik adımları dakika dakika birleşiyor; gün ekranı kaynağı gösteriyor. Veritabanı sürümü değişmedi (v8).

- Önceden bir saatte bilekliğin tek bir takılı dakikası bile varsa o saatin tamamı bileklikten sayılıyordu; bileklik çıkarıldıktan sonra telefonla atılan adımlar kayboluyordu.
- `StepMath.splitHours`: bilekliğin takılı olduğu dakikalarda (`band_minutes`) bileklik, diğer dakikalarda telefon sayılır. Telefonun kayıtları (Xiaomi sağlayıcısında her kaydın başı ve sonu, telefon sayacında saat dilimi) kendi süresine eşit yayılır ve yalnızca takılı olmayan dakikalara düşen kısmı eklenir.
  - Dakika satırı olmayan ya da eksik olan saatler (0.23.0 öncesi, saatin yeniden gönderdiği parça) eskisi gibi bütünüyle bileklikten sayılır.
  - Takılı ama adımsız dakika gerçek sıfırdır, telefonla doldurulmaz.
- `StepSources`: gün toplamları (`BandDirect.remerge`) ve saatlik grafik (`DayHours`) aynı hesabı kullanır, böylece grafik toplamı gün toplamına eşittir.
- Gün ekranında saatlik çubuklar iki renkli: alt kısım bileklik, üst kısım telefon. Altında "Bileklik / Telefon" toplamları ve bilekliğin takılı kaldığı süre.
- Health Connect üzerinden gelen bileklik verisi eskisi gibi saat saat birleşir.

## 0.23.1

0.23.0'daki dakika birleştirmesi düzeltildi. Veritabanı sürümü değişmedi (v8).

- 0.23.0'da bir saatin dakika satırları varsa saatlik tablo tamamen yok sayılıyordu. Saat eski bir günün yalnızca bir parçasını yeniden gönderdiğinde o saatin dakikaları eksik kalıyor, gün düşük görünüyordu (telefonda 13 Kasım 6.167 yerine 5.531).
- `StepMath.withMinuteHours` artık her saat için dakika toplamı ile saatlik tablonun büyüğünü alır. 0.22.1'den beri saatlik tabloda kopya oluşmadığı için büyük değer şişmez.

## 0.23.0

Bileklik adımları dakika dakika saklanıyor. Veritabanı sürümü 7'den 8'e çıktı.

- Yeni tablo `band_minutes` (`minute` = dakikanın başı, UTC saniye; `steps`). Bileklikten gelen her takılı dakika buraya yazılır (`StepRepository.saveBandMinutes`). Anahtar dakika olduğu için aynı dosya tekrar gelse de, iki dosya aynı saati paylaşsa da her dakika bir kez sayılır.
  - Takılı ama adımsız dakika 0 olarak yazılır, yani o saat gerçek sıfırdır ve telefon adımıyla doldurulmaz. Takılmayan dakika yazılmaz.
  - `loadBandHours` dakika satırı olan saatleri dakikalardan toplar, diğer saatler (0.23.0 öncesi ya da 90 günden eski) `band_hours` tablosundan `MAX` ile gelir (`StepMath.withMinuteHours`).
  - Dakikalar 90 gün tutulur (`MINUTE_DAYS`), daha eskisi silinir; o günlerin saatlik toplamları `band_hours` içinde kalır. 90 günlük dakika verisi yedeğe yaklaşık 2–3 MB ekler.
- Geçiş 7 → 8 yalnızca yeni tabloyu oluşturur, var olan veriye dokunmaz. Eski yedekler geri yüklenebilir (tabloyu içermiyorlarsa atlanır).
- Tarih aralığı silme `band_minutes` satırlarını da siler.

## 0.22.1

Bileklik adımlarının fazla sayılması düzeltildi. Veritabanı sürümü değişmedi (v7).

- Bileklik bazı isteklere aynı gün dosyasıyla cevap veriyor. Saatler istenen dosyanın kimliğiyle kaydedildiği için aynı saat `band_hours` içinde birkaç kez (bazen 16 kez) duruyordu ve `loadBandHours` bunları `SUM` ile topluyordu. Gece saatleri en çok etkileniyordu; 2–15 Kasım'da gerçek 66.126 adım 79.331 görünüyordu.
  - Saatler artık dosyanın kendi içindeki kimlikle kaydedilir (`BandFile.source`); onay (`HEALTH_ACK`) yine istenen kimlikle gider.
  - Bileklik istenenden farklı bir dosyayla cevap verirse logcat'e `file <istenen> answered with <gelen>` yazılır; testler: `XiaomiFileFetchTest`.
  - `loadBandHours` her saat için `MAX` alır, böylece eski çift kayıtlar da tek sayılır. Son 30 günün bileklik günlükleri bir sonraki eşitlemede (`remerge`) yeniden hesaplanır.

## 0.22.0

Otomatik yedek, okuma kaydını paylaşma, dinlenme nabzı açıklaması. Veritabanı sürümü değişmedi (v7).

- Otomatik yedek (isteğe bağlı, Ayarlar → Veri → "Otomatik yedek"). Açınca Android'in klasör seçicisi açılır; seçilen klasöre hemen bir yedek yazılır, sonra günde bir kez (gece yarısından sonraki ilk 15 dakikalık işte) yenisi yazılır (`AutoBackup`, `StepUpdater.refresh` içinden).
  - Dosya adı `fitwren-otomatik-yedek-YYYY-AA-GG.json`; elle alınan yedekle aynı biçimde, "Yedeği geri yükle" ile açılır.
  - Son 7 günün dosyası tutulur, daha eskiler ve aynı günün eski kopyaları silinir (`AutoBackup.outdated`). Klasördeki başka dosyalara, elle alınan yedeklere de, dokunulmaz.
  - Yazılamazsa (klasör silinmiş, kart çıkarılmış, yer kalmamış) yarım dosya silinir, satırda "Klasöre yazılamadı" yazar ve en erken bir saat sonra yeniden denenir.
  - Klasör seçimi `auto_backup` tercihlerinde durur, yedeğe girmez. Yeni izin yok; klasöre erişim Android'in dosya seçicisiyle verilir.
  - SD karttaki ya da bulutla eşitlenen bir klasör seçilirse yedek, telefon sıfırlansa da kalır.
- Yedek yazılırken satırlar tek tek dosyaya gider (`Backup.write`). Önceden bütün veritabanı bellekte tek bir metin olarak kuruluyordu; aylarca dakikalık nabız verisi birikince bellek yetmeyebilirdi. Dosya biçimi aynı. Geri yükleme hâlâ dosyayı bütün olarak okur.
- Okuma kaydı 60 yerine 400 satır tutar (arka planda yaklaşık bir buçuk gün), böylece sabahki bileklik eşitlemesi akşam hâlâ görülür. Pencerede son 120 satır görünür; yeni "Paylaş" tuşu bütün kaydı, ilk satırında sürüm ve telefon modeliyle, metin olarak gönderir. Her satırda bütün dosya yeniden yazılmaz: satır dosyanın sonuna eklenir, dosya arada bir kısaltılır (`okuma-kaydi.txt`; eski `okumalar.txt` ilk açılışta taşınır).
- Nabız kartı ve nabız detay sayfası, dinlenme nabzı gösterilmeyen günde nedenini yazar: bileklik gece takılı değildi (`heart_resting_missing`; yalnız doğrudan bileklik bağlantısında).
- Yeni testler: `AutoBackupTest` (günde bir kez, başarısız denemeden sonra bekleme, hangi dosyalar silinir).

## 0.21.1

Projenin baştan sona taranmasında bulunan hataların düzeltmeleri. Yeni özellik yok. Veritabanı sürümü değişmedi (v7).

- Hafta sonu hedefi (`AppSettings.goalOn`) daha önce widget'larda, takvimde ve seride sayılıyordu; şimdi kalan yerlerde de sayılır: bu haftanın görevleri (uygulama ve widget, `ChallengeMath` içinde `goalOf`), aylık PDF raporundaki hedef günleri ve çubuk renkleri (`ReportDay.reached`), Bugün sayfasındaki hafta çubukları ve paylaşım kartı, uyku karşılaştırmasındaki "hedefe ulaşılan gün" ayrımı (`SleepInsights`).
- HyperOS adım kaydı açıkken saatler bizim tabloda değil, telefonun kendi kaydında durur. Aktif saat haritası, hedefe kalan süre için yürüyüş temposu (`StepPace`) ve Health Connect'e yazma (`HealthWrite`) yalnız bizim tabloya baktığı için boş kalıyordu. Üçü de artık `DayHours.since` üzerinden telefonun kaydını okur.
- "Bileklik varken telefonu sayma" açıkken saatlik grafikler bilekliğin gün toplamıyla aynı sayıyı verir: bileklik günlerinde telefonun saatleri eklenmez (`StepMath.shownHours`).
- Dinlenme nabzı: bilekliğin gece takılmadığı günde Nabız kartı, Geçmiş'teki gün ayrıntısı ve Sağlık widget'ı gündüz ölçümlerinden hesaplanan yüksek bir değer gösteriyordu (örneğin 64 yerine 77). 7 günlük eğilimde kullanılan kural (`HealthMath.restingDays`) artık tek gün için de geçerli; öyle bir günde değer yerine "-" yazar (`BandHealth.restingDay`).
- Uygulama kilidi: telefonu çevirince ya da dili değiştirince sayfa yeniden kurulduğu için PIN ikinci kez soruluyordu. Kilit durumu artık sayfada değil süreçte tutulur. Ayarlar'da kilidi açınca uygulama o anda kilitlenmez; uygulamadan çıkıp bir süre sonra dönünce kilitlenir.
- "Su ekle" kısayolu: uygulamaya son uygulamalar listesinden dönünce Android kısayolun isteğini yeniden veriyor, bu da ikinci bir bardak ekliyordu (`FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY` kontrolü).
- Su ve kat sayısı eklemeleri sıraya alınır (`Mutex`); aynı anda gelen iki ekleme (widget ve bildirim gibi) artık birbirini ezmez.
- Saate göre kadran: değişim bilekliğe ulaşmayınca 10 dakika sonra yeniden deneniyordu, ama araya giren herhangi bir alarm bütün alarmları yeniden kurduğu için bu deneme siliniyordu ve kadran bir sonraki değişim saatine kadar eski kalıyordu. Deneme zamanı artık saklanır (`band_face_retry_at`), ayrıca bileklik yeniden bağlanınca bekleyen kadran hemen ayarlanır (`FaceSchedule.onBandBack`).
- Gece yarısını geçen yürüyüş kayıtları: GPS yürüyüşü 0 adım kaydediyordu, köpek yürüyüşü yalnız gece yarısından sonraki adımları sayıyordu. İkisi de artık ilk günün kalan adımlarıyla yeni günün adımlarını toplar (`Walks.stepsSince`).
- "Tarih aralığını sil": tarih seçicideki tuşta "Kaydet" yazıyordu ve dokununca sormadan siliyordu. Tuş artık "Sil" der ve seçilen günleri gösteren bir onay penceresi açılır.
- "Bütün veriyi sil" biten sanal rotaları da siler (`routes_done`); önceden rota madalyaları kalıyordu.
- "Bugün kaç adım attım?" yanıtı (`StepAnswerActivity`): pencere kapatıldıktan ya da telefon çevrildikten sonra sesli okuma başlamaz ve arkada açık kalmaz.
- HyperOS uyarı kartlarındaki "Arka planda sürekli say" yazısının tırnak işaretleri ekranda görünmüyordu (TR, EN, DE, ES); düzeltildi.
- Yeni testler: `StepMath.shownHours`, hafta sonu hedefiyle görevler, aylık rapor ve uyku karşılaştırması, `FaceSchedule.alarmAt`, `Walks.stepsDuring`.

## 0.21.0

Doğum tarihi ve doğum günü kutlaması, daha kısık kuş ötüşü, yeni sürümü haber verme, Sağlık kartlarına detay sayfaları. Veritabanı sürümü değişmedi (v7).

- Ayarlar → Vücut ve mesafe'de yaş yerine doğum tarihi sorulur (`BirthDateDialog`). Tarih yazarak girilir, takvim bir dokunuş uzakta; 10–100 yaş arası seçilebilir. Yaş her gün doğum tarihinden hesaplanır (`AppSettings.ageOn`), nabız bölgeleri ve fitness yaşı bunu kullanır.
- Geçiş: önceden girilen yaş (`age` ayarı) doğum tarihi girilene kadar kullanılmaya devam eder; satırda "Girilmedi · şimdilik N yaş sayılıyor" yazar ve takvim o yaşın yılında açılır. Doğum tarihi girilince `age` da güncellenir.
- Doğum günü kutlaması: doğum gününde saat 09:00 civarı "İyi ki doğdun!" bildirimi gelir (`Reminders.birthdayCheck`, yılda bir kez). Telefon 09:00'da kapalıysa ya da doğum tarihi o gün girildiyse bildirim hemen gelir. 29 Şubat doğumlular, Şubat'ın 28 çektiği yıllarda 28 Şubat'ta kutlanır. Ayarlar → Bildirimler → "Doğum günü kutlaması" ile kapatılabilir; varsayılan açık, ama doğum tarihi girilmeden bir şey göndermez.
- Doğum tarihi ayarlarla birlikte tam yedeğe girer (`birth_date`, `birthday_notification`).
- Kuşun ötüşü (`BirdSong`: besleyince ve ötüş seçince) daha kısık ve yumuşak. Kullanıcı sesi çok yüksek ve kulak tırmalayıcı buldu.
  - Ses düzeyi 0,4'ten 0,12'ye indi (yaklaşık 10 dB, kulağa yarı yarıya daha sessiz).
  - Cıvıltı, Tril ve Ötüş 3–4 kHz yerine en çok 2,6 kHz'de çalar; kulak ve telefon hoparlörü en çok 3–4 kHz'de sert duyuyordu. Kumru zaten pesti, değişmedi.
  - Notalar karesi alınmış sinüsle yumuşak başlar ve biter; Tril 6 yerine 5 daha uzun notadan oluşur.
  - Ses artık medya sesinden çalar (`USAGE_MEDIA`), uygulama açıkken telefonun ses tuşlarıyla kısılır. Önceden sistem sesinden çalıyordu, o da çoğu telefonda zil sesine bağlı ve yüksek. Telefon sessiz ya da titreşimdeyken hiç çalmaz.
- Yeni sürüm çıkınca haber verme (isteğe bağlı, Ayarlar → Hakkında → "Yeni sürümü haber ver"). Kapalı başlar; Bugün sayfası bir kez "Yeni sürümleri haber vereyim mi?" diye sorar. Açıksa:
  - Günde bir kez, telefon internete bağlıyken bir `JobScheduler` işi (`UpdateJobService`, ağ koşullu, 24 saatlik) GitHub'daki son sürüm numarasını okur (`UpdateChecks`). Yeni sürüm her sürüm için bir kez "Güncellemeler" kanalında bildirilir; bildirime dokununca Bugün sayfası açılır.
  - Uygulama açılınca son yanıt 6 saatten eskiyse yine bakılır; bu durumda bildirim gönderilmez, kart yeter.
  - Bugün sayfasında "FitWren X çıktı" kartı çıkar: "Güncelle" mevcut onay penceresiyle APK'yı GitHub'dan indirip kurulum ekranını açar, "Sonra" o sürümün kartını gizler (daha yeni bir sürüm çıkınca kart yine gelir). Kart, sürüm kurulunca kendiliğinden kalkar.
  - Bulunan sürüm, bildirilen ve gizlenen sürüm kendi `update_watch` tercihlerinde durur (`UpdateWatch`), yedeğe girmez; aç/kapa ayarı `extras` içinde olduğu için yedekle taşınır.
- Ayarlar'daki "Güncellemeleri kontrol et" satırı ile Bugün kartı aynı indirme ve kurulum adımlarını kullanır (`UpdateFlow`). Satır, arka planda bulunmuş yeni sürümü dokunmadan önce gösterir.
- Yeni izin: `ACCESS_NETWORK_STATE` (Android 14+ ağ koşullu işler için istiyor; normal izin, sorulmaz).
- Sağlık sayfasındaki her karta (uyku, nabız, dinlenme nabzı, SpO₂, stres, toparlanma, egzersiz, aktivite, su, kilo) dokununca ayrı bir sayfa açılır. Sayfada ay takvimi var: her günün değeri günün kutusunda yazar, ay için üç özet sayı (ortalama, kayıtlı gün, en iyi gibi) üstte görünür. Önceki aylara oklarla geçilir. Kartın başlığında ok işareti var; kartın içindeki çubuklar, oklar ve nabız grafiği eskisi gibi kendi işini yapar.
- Takvimde bir güne dokununca altında o günün ayrıntısı açılır:
  - Uyku: toplam süre, yatış ve kalkış saati, uyku saatleri çizelgesi (gecenin her parçası; Health Connect evre saatlerini veriyorsa evreler satır satır), yatakta geçen süre, parçaların saatleri, uyku evreleri, uykuda nabız (grafikle) ve SpO₂ (`WearableHealth.sleepDay`, `BandHealth.sleepDay`).
  - Nabız ve dinlenme nabzı tek sayfada, iki seçenekle: günün en düşük, ortalama, en yüksek nabzı, saatlik grafik ve nabız bölgeleri. Takvim günlük ortalamayı ya da dinlenme nabzını gösterir (`BandPeriod.heartDaily`).
  - SpO₂ ve stres: ortalama, en düşük ve en yüksek değer saatiyle, 24 saatlik grafik, stres düzeylerinin payı (`WearableHealth.readings`).
  - Toparlanma: o günün puanı, o gecenin uykusu ve dinlenme nabzı önceki 7 günün ortalamasıyla (`Recovery.days`).
  - Egzersiz: o günkü her egzersiz başlangıç ve bitiş saatiyle. Aktivite: aktif kalori, adım, mesafe.
  - Su: içilen miktar, hedef, bardak sayısı. Kilo: o günün kaydı, önceki ölçüme göre değişim, VKİ; o gün için kilo ekleme ya da düzenleme.
- Bileklik verisi önce, yoksa Health Connect okunur. Bileklik uyku evrelerinin saatini göndermediği için bileklikten gelen gecelerde çizelge uykuda geçen parçaları gösterir.
- Yeni metinler 12 dilde; çubuk ipucu karta dokunmayı da anlatır.

## 0.20.5

Baştan sona inceleme sonrası düzeltmeler. Veritabanı sürümü değişmedi (v7).

- Kuş widget'ı ve canlı duvar kâğıdı kuşu madalyaların tamamıyla çizer (`Avatar.keptAchievements`): erken kalkan grubu ve 0.17'de gelen madalyalar (mesafe, su, uyku, rota) uygulamanın sakladığı madalyalardan (`KeptMedals`) gelir. Önceden güneş, gözlük, çiçek, uyku başlığı ve sırt çantası widget'ta ve duvar kâğıdında hiç görünmüyordu; duvar kâğıdı saklanan madalyaları da okumuyordu.
- Health Connect bileklik kaynağı (`WearableSteps.bandHourly`) FitWren'in kendi yazdığı kayıtları ve telefonun kendi kaydını (`android` kaynağı) bileklik saymaz. "Bileklik varken telefonu sayma" açıkken telefon adımları artık eklenmez.
- Hafta sonu hedefi Hafta, Ay ve Yıl widget'larında, Geçmiş'teki yıl özetinde (`AchievementMath.year`) ve kuşun "dün hedefi kaçırdın" hâlinde (`Avatar.mood`, dünün hedefi) de kullanılır.
- Uygulama gece yarısı açık kalırsa tarih kendiliğinden yenilenir; önceden yalnızca `onResume`'da yenileniyordu.
- Bileklik uyarı bildirimleri (pil azaldı, bağlantı koptu) Ayarlar sekmesini açar: sekme adı büyük-küçük harf ayırmadan eşleşir.
- Uyku: gece arada uyanınca bileklik uyku dosyasına her parça için ayrı bir özet yazar. Uygulama yalnızca son özeti alıyordu, gece birkaç dakika görünüyordu (bileklikte 3 saat, uygulamada 18 dk). Artık bütün parçalar toplanır (`XiaomiSleepDetails`); toplam, yatış ile kalkış arasından uzun olamaz. Veri bloğu olmayan bilinmeyen türler uzunluğuna bakılmadan atlanır, sonraki özetler kaybolmaz. Aynı gece bileklikten iki kez gelirse, gece bitmeden alınmış kısa kopya tam gecenin üstüne yazılmaz (`BandHealth.saveSleep`). Her uyku dosyası log'a yazılır. Önceden kaydedilmiş geceler değişmez, çünkü bileklik dosyaları gönderdikten sonra siler.
- Sağlık sayfasındaki 7 günlük grafiklerde gün adları kısaltmayla yazılır (Pzt, Sal…); tek harf Türkçede iki kez P ve iki kez C veriyordu.
- Geçmiş'teki gün ayrıntısında ve Saat saat widget'ında, bilekliğin veri gönderdiği saatlerde bileklik sayısı kullanılır (`DayHours`), gün toplamıyla aynı kural. Bilekliğin veri gönderdiği günlerde yürüyüş/koşu satırı gösterilmez, çünkü bileklik adımlarında bu ayrım yoktur ve sayılar toplamı tutmuyordu.
- Tam yedek, bitirilen sanal rotaları da (`routes_done`) taşır. Başlatılan rota ve başlangıç günü zaten yedekteydi, ilerleme de adımlardan hesaplanıyor. Önceden geri yüklemeden sonra bitmiş rota sayısı sıfırdan başlıyordu.
- Dinlenme nabzı, toparlanma ve fitness yaşı yalnızca bilekliğin gece takıldığı günlerden hesaplanır (`HealthMath.restingDays`). Gece takılmayan günlerde en düşük nabız gündüzden geliyor, 10–15 atım yüksek çıkıyordu (11–13 Kasım: 77–81, önceki günler 64–67; fitness yaşı 27'den 40'a çıkmıştı). Bileklik hiç gece takılmadıysa bütün günler kullanılır.
- Bilekliğe hava durumu en fazla dakikada bir gönderilir. Uygulama açılınca eşitleme, yeniden bağlanma ve bilekliğin kendi isteği birkaç saniye içinde üç kez gönderiyordu.
- Xiaomi bulutunda eksik bilgili paylaşılan ev atlanır; önceden sunucuya "null" adlı ev soruluyordu.
- Bilekliğin hava durumu için Open-Meteo'ya giden koordinatlar iki ondalığa (yaklaşık 1 km) yuvarlanır.
- Performans:
  - `LiveStepMonitor` okumaları en fazla saniyede bir kaydeder (`Channel.CONFLATED`), `StepCounterService` toplu gelen olaylardan yalnızca sonuncusunu işler. Okuma sayaç toplamını taşıdığı için adım kaybı olmaz.
  - Erken kalkan günleri her adımda değil, bugünün adımı 250 artınca, gün değişince ya da bileklik eşitlenince yeniden hesaplanır.
  - Açılış sayısı (`Settings.Global.BOOT_COUNT`) süreç başına bir kez okunur.
  - `StepRepository.today()` tek gün sorgusu kullanır; Bugün sayfasındaki seri koruma önerisi `remember` ile saklanır.
- Temizlik: kullanılmayan 10 metin (12 dilde), `ic_food` ve `ic_stairs` simgeleri, `ExtrasDao.loadNotes`, `MainActivity.TAB_TODAY` silindi. `SmartGoal.weekOf` yerine `weekStartOf`, iyi gece sınırı tek yerde (`SleepInsights.GOOD_NIGHT_MINUTES`). "Hedefe yaklaşınca" açıklaması `formatted="false"`.
- CI: `checkout`, `setup-java`, `setup-gradle`, `upload-artifact` v5'e geçti (Node.js 20 uyarısı); işe yaramayan "Gradle projesi var mı" adımı kaldırıldı.
- Belgeler: README ve mağaza metninde internet kullanımı (hava durumu, kadran mağazası), 14 widget, eksik izinler, Güneş eşyasının koşulu ve kırık eşya tablosu düzeltildi. F-Droid sürüm notları 45–49 eklendi.

## 0.20.4

- Kuş ekranı (`BirdDialog`): kuş resmi üstte sabit, besleme, renk, tür, ötüş ve aksesuar seçenekleri altında ayrı kayıyor. Değişiklik yapınca kuşu görmek için yukarı kaydırmak gerekmiyor.

## 0.20.3

- Bugün sayfası kartları hizalandı: "Günün sözü" ve içeriği kısa kalan diğer kartlar (tatil, izin, uyarı, yürüyüş planı vb.) artık tam genişlikte. "Seri" ve "Bu hafta" kartları yan yana aynı yükseklikte (`IntrinsicSize.Min` + `fillMaxHeight`).

## 0.20.2

- Açılışta ve güncellemeden sonra görülen ANR (uygulama yanıt vermiyor) giderildi. Sebep: `SystemEventReceiver` canlı bileklik bağlantısından eşitleme sonucunu 60 s bekliyordu; bileklik uzaktayken bu, arka plan yayın sınırını (~60 s) aşıyordu.
- `BandLive.syncNow(foreground)`: arka plan çağrısı bileklik bağlı değilken hiç beklemez, bağlıyken en fazla 20 s bekler. Elle "Eşitle" eskisi gibi 60 s bekler.
- `SystemEventReceiver`: açılış, güncelleme ve saat olaylarında yalnızca telefon sayacı okunur (en fazla 15 s), bileklik ve Health Connect ayrı bir işte (`READ_SYSTEM_JOB_ID`, kaynak "Sistem") eşitlenir. Hatırlatma alarmlarında tam okuma en fazla 35 s sürer, sığmazsa yine işe devredilir; hatırlatma kontrolleri her durumda çalışır.
- `StepUpdater.refresh`: telefon sayacı kaydedilip widget'lar bileklikten önce güncellenir, eşitlemeden sonra bir kez daha güncellenir. Parametre adı `sensorTimeoutMs`.
- `ReadOnceService`: işe toplam 150 s sınır, WakeLock bu sınırla uyumlu.
- `SystemEventReceiver` artık dışa kapalı (`exported="false"`): başka uygulamalar su ekleyemez veya hatırlatma tetikleyemez. Sistem yayınları ve uygulamanın kendi alarmları gelmeye devam eder.

## 0.20.1

(0.15.2 için yazılmış ama 0.20.0 birleştirmesine girmemiş eklemeler.)

- Erken kalkan madalyası HyperOS kaydı olmadan da hesaplanır: telefonun saatlik kaydı ve bilekliğin saatleri (bileklik saati önce), 08:00'den önce en az 1.000 adım (`StepMath.earlyBirdDays`).
- Geçmiş günlerde eksik telefon adımları (ör. yeniden başlatma öncesi son okumadan sonraki adımlar) Health Connect'teki telefonun kendi kaydından (veri kaynağı `android`) doldurulur. Sadece son 3 gün, bugün hariç; gün toplamındaki eksik, Health Connect'in önde olduğu saatlere dağıtılır (`PhoneHealthSteps`, `StepMath.phoneGaps`). Uygulama açılınca çalışır, READ_STEPS izni gerekir.
- "Arka planda sürekli say" açıklamasına "çoğu telefonda gerekmez" notu.
- 15 dk işi geç kalınca hemen ikinci kez çalışabiliyordu; 2 dakika içindeki ikinci çalışma atlanır.

## 0.20.0

- Kuş türleri (`BirdSpecies`): çalıkuşu, baykuş (seviye 3), papağan (6), kartal (10). Seçilen tür ve renk uygulamada, Kuş widget'ında, canlı duvar kâğıdında ve kadran tasarımcısının bilekliğe gönderdiği kuş resimlerinde çizilir.
- Tohumlar ve besleme (`Seeds`): her 1.000 adım bir tohum. Kuşu besle (1 tohum, kuş zıplar ve öter), tüy rengi (30–100 tohum) ve ötüş (20–40 tohum) al. Ötüşler `ui/BirdSong.kt` içinde sesten üretilir, ses dosyası yok.
- Aksesuarlar: kazanılanlar kuş penceresinden takılıp çıkarılır; yeni gözlük (42 km), çiçek (7 gün su), uyku başlığı (7 gece uyku), sırt çantası (ilk rota).
- Canlı duvar kâğıdı (`wallpaper/BirdWallpaper.kt`, Ayarlar → Görünüm ve dil): gündüz ve gece göğü; kuş günün adımı hedefe yaklaştıkça yuvadan dala uçar, dakikada bir yenilenir, yalnızca ekrandayken çalışır.
- Yürüyüş araçları kartı (Bugün):
  - Tempo metronomu (`walk/MetronomeService.kt`, dakikada 60–180 adım, bildirimle çalışır).
  - Köpek gezdirme: başlat ve durdur, aradaki adımlar `walks` tablosuna yazılır.
  - GPS ile yürüyüş (`walk/WalkRecordService.kt`): konum izni yalnızca bu düğmeye basınca istenir ve yalnızca kayıt sırasında kullanılır. Mesafe ve rota kaydedilir, kayıtlı yürüyüşlerde rota çizilir. `ACCESS_FINE_LOCATION` artık Android 12 ve üstünde de isteniyor.
- Kat sayacı (`sensor/FloorCounter.kt`): basınç sensörü olan telefonlarda, uygulama açıkken, arka planda sürekli sayma açıkken ve GPS yürüyüşünde çalışır. Adım atılırken iki dakika içinde 3 m yükselme bir kat sayılır; asansör ve hava değişimi sayılmaz. Sensör yoksa hiçbir yerde görünmez.
- Uygulama kilidi: 4–8 haneli PIN (SHA-256 özetiyle saklanır) ve isteğe bağlı parmak izi ya da yüz (Android 9 ve üstü). Uygulama 30 saniyeden uzun arka planda kalınca yeniden kilitlenir.
- Sade görünüm: Bugün sayfasında yalnızca büyük yazıyla adım, hedef ve ilerleme.
- İlk açılış rehberi: yalnızca yeni kurulumda (eski kullanıcılar atlar). Hoş geldin, günlük hedef, boy-kilo ve adım izni sayfaları var.

## 0.19.0

- Hedefe kalan süre (`data/StepPace.kt`): son 14 günün en hareketli saatlerinden kendi yürüme hızın (dakikada 80–125 adım, veri yoksa 100) bulunur; Bugün'de halkanın altında ve geniş Bugün widget'ında "Hedefe ≈ 25 dk yürüyüş kaldı".
- Yemek karşılığı (`data/Foods.kt`): yakılan kalori "≈ 2 × simit" gibi gösterilir (hamburger, simit, çikolata, kola, elma).
- Günün sözü: Bugün'de her gün başka bir söz (12 dilde 15 söz); Ayarlar → Görünüm ve dil'den kapatılabilir.
- Eğilim kartı (Geçmiş): bu ayın ilk günleri geçen ayın aynı günleriyle, son 7 gün önceki 7 günle yüzde olarak karşılaştırılır.
- Aktif saat haritası (Geçmiş): son 8 haftada her gün ve saat için ortalama adım, 7 × 24 kare; en hareketli saat yazılır.
- Yıl sonu hikâyesi: Aralık ve Ocak'ta Geçmiş'in başında, ayrıca her yıl kartında "Hikâyeyi aç"; kaydırmalı sayfalar (toplam adım, yol, en iyi gün ve ay, hedef günleri, madalyalar) ve metin olarak paylaşma.
- Toparlanma puanı (Sağlık): dün geceki uyku önceki haftayla, dinlenme nabzı ortalamayla karşılaştırılır; 0–100.
- Fitness yaşı (Sağlık): dinlenme nabzından Uth formülüyle VO2max, son 30 günün günlük adımıyla küçük düzeltme; yaşa göre ortalamayla karşılaştırılır.
- Yeni madalyalar (`data/ExtraMedals.kt`): mesafe (10–1000 km), su serisi (3–100 gün), uyku serisi (7 saat ve üstü, 3–30 gece), rota bitirme (1–7 rota; bitirilen rotalar artık saklanır).

## 0.18.0

- Sabah özeti (Ayarlar → Bildirimler, saat 6–10 arası seçilir, `background/ExtraReminders.kt`): dünkü adım, bileklik ya da Health Connect varsa gece uykusu ve bugünün hedefi.
- Rekor bildirimi: bugün önceki en iyi günü ya da bu hafta en iyi haftayı geçince bir kez bildirim (en az 7 günlük geçmiş gerekir). 15 dakikalık okumadan sonra bakılır.
- Hareketsizlik hatırlatması: 10:00–20:00 arası her saat başı, önceki saatte 250 adımdan az yürünmüşse bildirim (`DayHours`: telefonun saatlik kaydı, bilekliğin saatleri öncelikli). Tatilde susar.
- Yürüyüş saati planı: haftanın günlerine saat; saatinde bildirim, o saat ya da sonrakinde 1.500 adım varsa Bugün'deki kartta işaretli.
- Ayın raporu bildirimi: her ayın 1'inde 10:00'da, dokununca Geçmiş açılır.
- Bileklikte hedef kutlaması (bileklik doğrudan bağlıyken): hedefe ulaşınca günde bir kez bilekliğe kuşlu bildirim gider, bileklik titrer.
- Uygulama kısayolları (`res/xml/shortcuts.xml`): Su ekle (bir bardak ekler), Bugün, Kaç adım?
- Su kutucuğu (`tile/WaterTile.kt`): bildirim panelinden bir bardak ekler, bugünkü suyu gösterir.
- "Bugün kaç adım attım?" (`StepAnswerActivity`): cevabı gösterir ve sesli okur. Kısayoldan her zaman çalışır; Google Asistan'ın `GET_EXERCISE_OBSERVATION` App Action'ı uygulama Play Store'dan kurulunca devreye girer.

## 0.17.0

- Güne not (`data/DayData.kt`, tablo `day_notes`): Geçmiş'te seçili günün kartında "Not ekle"; en fazla 120 karakter, takvimde günün altında küçük nokta.
- Günü elle düzelt (tablo `day_overrides`): yazılan sayı o günün telefon ve bileklik sayımının yerine geçer (`MERGED` sorgusunda önce gelir); "Sayılana dön" ile silinir.
- Tatil modu (Ayarlar → Hedefler, en fazla 90 gün): seçili günler seri için joker gibi sayılır ama joker harcanmaz (`AppSettings.vacationDays`), seri, yaklaşma, su ve kilo hatırlatmaları susar, Bugün'de tatil kartı görünür.
- Hafta sonu hedefi (`AppSettings.goalOn`): cumartesi ve pazar için ayrı günlük hedef; seri, madalya, takvim, halka, widget ve hatırlatmalar o günün hedefini kullanır.
- Aylık ve yıllık hedef (`data/PeriodGoals.kt`): Bugün'de ilerleme çubuğu, bu tempoyla ulaşılacak gün ya da yetişmek için gereken günlük adım.
- Tam yedek (`data/Backup.kt`, Ayarlar → Veri): bütün tablolar ve uygulama ayarları tek JSON dosyasında; geri yükleme verinin yerine geçer. Bileklik eşleşmesi, adım kaynağı ve kadran ayarları yedeğe girmez.
- Verileri silme (`DataEraser`): bir tarih aralığı ya da her şey (ayarlar kalır).
- CSV dışa aktarma `tarih,adim,su_ml,kilo_kg,uyku_dk` sütunlarını yazar; içe aktarma adım sütununu okumaya devam eder.
- Health Connect'e yazma (`data/HealthWrite.kt`, isteğe bağlı): saatlik adımlar sabit kimlikli `StepsRecord` olarak yazılır, yeniden yazınca üstüne gelir; yarım saatte bir, son 2 gün (ilk açılışta 7 gün). Adımlar Health Connect'ten okunurken çift sayılmasın diye çalışmaz.
- Veritabanı 7. sürüm: `day_notes`, `day_overrides`, `walks`, `floors` tabloları (göç ile, eski veri korunur).

## 0.16.0

- Hızlı ayar kutucuğu (`tile/StepTile.kt`, Android 7+): bildirim panelinde bugünün adımı ve hedef yüzdesi (Android 10+ alt satırda), hedefe ulaşınca kutucuk etkin görünür; dokununca Bugün sekmesi açılır. Panel her açıldığında yeniden okunur.
- Akıllı hedef (Ayarlar → Hedefler, varsayılan kapalı, `data/SmartGoal.kt`): açıksa haftanın ilk günü (gece yarısı alarmı ya da uygulama açılışı) günlük hedef son 28 tam günün ortancasının %10 fazlasına doğru, en fazla %10 değişir, 500'e yuvarlanır, en az 3.000. En az 14 gün adım gerekir. Açıldığı hafta değiştirmez; elle hedef değiştirilince yeni hedeften devam eder. Ayarlar satırı son değişikliği ya da gelecek haftanın önerisini gösterir.
- Uyku ve adım (Sağlık, `data/SleepInsights.kt`): seçili dönemde 7 saatten uzun ve kısa uykudan sonraki günlerin ortalama adımı, ve hedefe ulaşılan / ulaşılmayan günlerin gecesindeki ortalama uyku. Her grupta en az 3 gün gerekir; uyku uyanılan güne yazılır, bugün sayılmaz.
- Aylık PDF raporu (Geçmiş → "<ay> raporu (PDF)", `data/MonthReport.kt`, `data/PdfReport.kt`): Android'in `PdfDocument`'ıyla iki sayfa A4: toplam, ortalama, hedef günleri, en iyi gün, mesafe, kalori, önceki aya göre değişim, su ve kilo (varsa), uyku ve dinlenik nabız ortalaması (bileklik ya da Health Connect açıksa), hedef çizgili günlük grafik, haftalar; ikinci sayfada gün gün adım, mesafe, kalori ve su. Dosya paylaşım/kaydetme ekranıyla kaydedilir, internet kullanılmaz.

## 0.15.2

- Tam zamanlı alarmlar satırı Bildirimler sayfasına taşındı.
- Ayarlar → Adım kaynağı → "Bileklik varken telefonu sayma" (varsayılan kapalı, `WearableSteps.isBandOnly`): açıksa bilekliğin veri gönderdiği günlerde gün toplamı yalnız bileklikten gelir (`StepMath.bandDays`); telefon sadece bilekliğin hiç veri göndermediği günlerde kullanılır.
- Bileklik ve telefon her zaman saat saat birleşir (`StepMath.mergeMixed`): bilekliğin takılı olduğu saatlerde yalnız bileklik, diğer saatlerde telefonun saatlik kaydı. Önceden HyperOS kaydı kapalıyken günün büyük toplamı alınıyordu, telefon fazla sayınca bilekliği eziyordu. Telefonun saatlik kaydı olmayan eski ya da içe aktarılmış günlerde eski kural (günün büyüğü) kalır.
- Özel ROM'lar (crDroid, LineageOS): Xiaomi telefonda MIUI'nin adım kaynağı (`com.miui.providers.steps`) yoksa "Xiaomi adımları" açık kalmış olsa bile kullanılmaz; adımlar telefonun sayacından okunur. Lineage tabanlı ROM'da pil kartı MIUI'nin otomatik başlatma adımlarını değil, yalnızca pil optimizasyonu muafiyetini gösterir.
- Tam zamanlı alarmlar (Ayarlar → Bildirimler): Android 14 ve sonrasında yeni kurulumda bu izin kapalı gelir ve gece yarısı kaydı, hatırlatmalar ve saate göre kadran bir saate kadar gecikebilir. Satır izin ekranını açar; izin verilince alarmlar yeniden kurulur (`Schedules.setAlarm`, `SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED`).

## 0.14.1

- Kuşun ruh hali: FitWren kadranlarında ve kadran tasarımında kuş artık adım hedefi yüzdesine bağlı bir resim listesi (`watchface/make_faces.py`, `MOODS`): %0 uykulu, %25 uyanık, %60 neşeli, %100 kutlama (konfeti). Tasarımda "Kuş" seçeneklerine "Hedefe göre" eklendi; "Neşeli" ve "Uykulu" kuşu sabit tutar.
- Kadranda hava durumu: FitWren kadranlarında (Yol hariç) ve tasarımda hava simgesi (bilekliğin hava kodu, kaynak 3031) ve sıcaklık (°C, kaynak 2031). Bileklik hava durumunu FitWren'in gönderdiği bilgiden alır. Tasarımda "Görünüm" sekmesinden gizlenebilir.
- Ekran kapalıyken görünüm: her FitWren kadranının içinde Mi Create'in AOD projesi (`<kadran>/AOD/AOD.fprj`): siyah üstünde sönük saat, tarih ve küçük kuş.
- Tasarım paylaşma: kadran tasarımının "Tema" sekmesinde "Tasarımı paylaş" tasarımı (fotoğrafı JPEG olarak içinde) `fitwren-kadran.json` dosyasına yazar ve paylaşım menüsünü açar; "Tasarım içe al" böyle bir dosyayı açar (`FaceDesigner.export` / `importDesign`).
- Saate göre kadran (Saat kadranları → "Saate göre kadran"): gündüz ve gece kadranı ile başlangıç saatleri seçilir; FitWren o saatlerde aktif kadranı değiştirir (`background/FaceSchedule.kt`, AlarmManager). Bileklik bağlı değilse 10 dakika sonra yeniden dener.
- Mi Band 6 kadranı (Ayarlar → Bileklik → Saat kadranları): Mi Band 6 için yapılmış `.bin` kadran dosyası (`UIHH` başlıklı) bilekliğin ürün yazılımı kanalından gönderilir (`band/HuamiFaceUpload.kt`, Gadgetbridge'in UpdateFirmwareOperation2020'sinden): parça boyu istenir, dosya boyu ve CRC32 bildirilir, dosya bilekliğin bildirdiği yerden parça parça gönderilir. Yer yoksa ya da şarj azsa ayrı uyarı gösterilir.
- Mi Band 5, Mi Band 6 ve Amazfit Band 5'in dakika kayıtları 8 bayt okunur (önceden 4 bayt sayılıyordu, Gadgetbridge ile aynı).

## 0.13.3

- Kadran tasarla (Saat kadranları → "Kadran tasarla", Mi Band 8): hazır renk geçişleri ya da kendi fotoğrafın arka plan olur; saat, dakika, yazı ve hedef çubuğu renkleri ile kuş (neşeli, uykulu, yok) seçilir, önizleme anında güncellenir. Kadran telefonda üretilir: FitWren'in beyaz-siyah şablon kadranı (`assets/designer/template.bin`) açılır, resimleri değiştirilir ve dosya yeniden yazılır (`band/XiaomiFaceFile.kt`; dosya yapısı `watchface/facebin.py` ile derlenmiş kadranlarda doğrulandı). Saat ve dakika için 7 rakam stili (kalın, ince, eğik, tırnaklı, daktilo, içi boş, LCD), saatin yeri (üstte, ortada, altta; şablondaki parçaların y konumu dosyada kaydırılır), 8 hazır tema, arka planı karartma, tarih / adım / hedef çubuğu / nabız ve pil ayrı ayrı gizlenebilir (gizlenen parçanın resimleri saydam yapılır). Tasarım ekranında önizleme üstte sabit durur; seçenekler altında Tema, Saat, Arka plan, Renkler ve Görünüm sekmelerindedir, "Bilekliğe yükle" en altta sabittir, "Geri al" ve "Sıfırla" üstte. Fotoğraf önizlemede parmakla kaydırılır ve iki parmakla büyütülür; tasarım ayarları saklanır. Her tasarım yeni bir kadran numarası alır; yenisi yüklenince bir önceki tasarım bileklikten silinir.
- Başka bir cihaz için yapılmış kadran dosyası seçilince uyarı: dosyadaki önizleme boyutu bilekliğinkine (Mi Band 8: 122 x 310) uymuyorsa "Yine de yükle" sorulur.
- Kadran mağazası (Ayarlar → Bileklik → Saat kadranları → Kadran mağazası, şimdilik Xiaomi Smart Band 8): Xiaomi'nin ücretsiz kadranları ad, resim, kategori ve açıklamayla ızgarada gösterilir; ada göre aranır, kategoriye göre süzülür. "Yükle" dosyayı Xiaomi'den indirir, MD5'ini mağazanın verdiği değerle karşılaştırır ve bilekliğe gönderir. Uygulamada yalnızca kadran numaraları var; ad, resim ve dosya her açılışta Xiaomi'den (`watch-appstore.iot.mi.com`, giriş gerekmez) gelir, her sorgu dört öneri daha getirir. Mağazadan yüklenen kadranın adı ve resmi saklanır ve kadran listesinde görünür.
- FitWren kadranları (Mi Band 8): kuşlu dokuz kadran (FitWren, Gece, Yol, Analog, Neon, Dal, Dal Gece, Halka, Sade) uygulamayla gelir; Saat kadranları → "FitWren kadranları"ndan seçilip yüklenir. Kaynakları `watchface/make_faces.py` (Pillow) ile üretilen Mi Create projeleri; `.bin` dosyaları Windows'ta Mi Create derleyicisiyle derlenip `assets/faces/` altına konur. Dosyası olmayan kadran listede görünmez.

## 0.12.7

- Saat kadranları penceresi yenilendi: dosya seçilince kadranın önizleme resmi (dosyadaki LVGL resmi, RLE v1/v2 açılır) ve adı gösterilir, "Yükle" ile gönderilir. FitWren'den yüklenen kadranların resmi saklanır ve listede görünür (bileklik resim göndermez). Kullanılan kadran renkli, kadranlar "Bileklikle gelen" / "Senin yüklediğin" diye ayrılır, silmeden önce sorulur.
- Bildirim uygulama listesinde uygulama simgeleri, arama kutusu ve kaç uygulamanın açık olduğu; onay kutuları yerine anahtarlar.

## 0.12.6

- Bileklik bildirimleri: "Hangi uygulamalar" ile tek tek uygulamalar kapatılabilir (varsayılan hepsi açık, `BandNotify.blocked`). "Sessiz saatler" (varsayılan 23:00–07:00) boyunca uygulama bildirimleri ve hatırlatmalar bilekliğe gitmez, aramalar yine gelir.
- FitWren hatırlatmaları bileklikte: hedef, seri, haftalık özet, kilo ve su bildirimleri ("hedef" ve "su" kanalları) bilekliğe de gider. Su eklenince yapılan sessiz güncelleme bilekliği yeniden titretmez.
- Bileklik pili (Xiaomi ailesi): bağlanınca ve her eşitlemede pil okunur (komut 2/78, yoksa 2/1). Ayarlar'daki cihaz kartında yüzde ve şarj durumu, yeni "Bileklik pili" widget'ı, %20'nin altında telefonda bir kez uyarı (Ayarlar'dan kapatılabilir; %30'u geçince ya da şarja takılınca yeniden kurulur).
- Telefonumu bul: bileklikteki "Telefonu bul" telefonu alarm sesiyle en yüksek seste çaldırır ve titretir; bildirimdeki "Buldum", bileklikten durdurmak ya da 1 dakika bitince durur. Bilekliği bul: cihaz kartındaki tuş bilekliği titretir (bağlantı açıkken).
- Hazır yanıtlar: bileklikte aramayı reddederken seçilen yanıt arayana SMS olarak gider (7/13, onay 7/14). Liste bağlanınca bileklikten okunur (7/9), Ayarlar'dan düzenlenip gönderilir (7/12). Arayanın numarası telefon durumu yayınından alınır (SMS, telefon durumu ve arama kaydı izinleri).
- Bileklikte hava durumu (varsayılan kapalı): Open-Meteo'dan (anahtarsız) saatte bir anlık durum, 7 günlük ve 24 saatlik tahmin çekilip bilekliğe gönderilir (komut 10/0, 10/1, 10/2; yer 10/7). Yer şehir aramasıyla ya da uygulama açıkken telefonun son konumuyla seçilir. Bileklik isteyince (10/3) son veri yeniden gönderilir.
- Bileklik alarmları (Ayarlar → Bileklik bildirimleri → Bileklik alarmları): alarmlar bileklikte kalır; FitWren listeyi okur (17/0), açıp kapatır, ekler (17/1), değiştirir (17/2), siler (17/4). Bir kez, her gün ya da seçilen günler.
- Takvim (varsayılan kapalı): önümüzdeki 7 günün etkinlikleri (en fazla 50, ilk hatırlatıcısıyla) her eşitlemede, değiştiyse bilekliğe gönderilir (12/1). Kapatınca bileklikteki takvim de kapatılır.
- Bileklik dili: tek dokunuşla bilekliğin menü dili FitWren'in diline ayarlanır (2/6, örneğin `tr_tr`). Saat biçimi (12/24) zaten her bağlantıda telefondan gidiyor.
- Bağlantı koptu uyarısı (varsayılan kapalı): bileklik bağlıyken bağlantı kopar ve 1 dakika içinde geri gelmezse telefonda uyarı çıkar; geri gelince uyarı kalkar. Bluetooth kapalıysa uyarı verilmez.
- Hava durumu: bileklikte Mi Fitness'tan kalan başka yerler varsa silinir (10/8) ve yer listesi FitWren'in yeriyle kurulur (10/6); yoksa bileklik "Bluetooth'u aç" diyordu. Mi Band 8 saatlik tahmini desteklemiyor (10/2 durum 1).
- Ayarlar sayfalara bölündü: ana sayfada konular (Adım kaynağı, Bileklik, Hedefler, Vücut, Su, Bildirimler, Görünüm, Veri, Hakkında) kısa özetleriyle listelenir, her biri kendi sayfasında açılır. Bileklik sayfası bildirimler, bileklik özellikleri ve uyarılar olarak gruplandı.
- Saat kadranları (Ayarlar → Bileklik → Saat kadranları): bileklikteki kadranlar listelenir (4/0), seçilir (4/1), kendi yüklenenler silinir (4/2). ".bin" dosyasından yeni kadran yüklenir: 4/4 ile kurulum istenir, 22/0 ile yükleme açılır, dosya `[0, 16, md5, boyut, dosya, crc32]` olarak 2048 baytlık parçalarla BLE yükleme kanalından (fe95 için 0055, sayaçsız şifreli) ya da SPP veri kanalından gönderilir, bitince kadran seçilir.
- Bildirimlerin gece durması: açık bağlantıda eşitleme sırasında bileklik 2 dakika hiç cevap vermezse bağlantı ölü sayılır ve yeniden kurulur. Bağlantı döngüsü beklenmeyen bir hatada durmaz. Bildirim dinleyicisi sistemce ayrılırsa yeniden bağlanmayı ister; bağlantı durmuşsa ilk gelen bildirim onu yeniden başlatır.

## 0.11.0

- Bileklik bildirimleri (Ayarlar → Bileklik bildirimleri, şimdilik Xiaomi ailesi): uygulama bildirimleri, gelen aramalar ve müzik kontrolü bilekliğe gider. Sesli gelen bildirimler gönderilir; bileklikte silinen bildirim telefondan da silinir. Arayan bileklikte görünür, bileklikten reddedilebilir (arama izniyle). Çalan şarkı bileklikte görünür; oynat, durdur, geç ve ses bileklikten yönetilir.
- Bunun için bağlantı açık kalır (`BandLive`). Kalıcı bildirim yok: FitWren bildirim erişimi iznini alır (`BandNotificationListener`) ve Android uygulamayı bu sayede açık tutar. Bileklik uzaklaşınca Android onu arka planda bekler (autoConnect), geri gelince yeniden bağlanılır.
- Bağlantı açıkken adımlar ve sağlık verileri aynı bağlantıdan 15 dakikada bir eşitlenir. "Eşitle" ve arka plan okumaları da bu bağlantıyı kullanır.

## 0.10.0

- Saate doğrudan bağlantı (Ayarlar → Saate doğrudan bağlan): FitWren, Xiaomi Smart Band 8 bilekliğe Bluetooth ile kendisi bağlanır ve dakikalık adımları okur. Mi Fitness ve Health Connect gerekmez. Bileklik saatleri ayrı tabloda (`band_hours`) saklanır ve telefonla saat saat birleştirilir. Uygulama açılınca ve 15 dakikada bir eşitlenir. Anahtar uygulama içinden Xiaomi hesabıyla giriş yapılarak alınır (QR kodlu giriş, şifre FitWren'e girilmez); elle girmek de mümkün. Bileklik aramada bulunmazsa adres elle yazılabilir. Bilekliğin takılı olduğu saatler (adım ya da nabız kaydı olan) adımsız olsa bile bileklikten sayılır; telefonun o saatlerde saydığı adımlar eklenmez. Şimdilik yalnızca adımlar okunur.
- Saate doğrudan bağlıyken nabız (dakikalık), SpO₂, stres ve uyku (süre ve evreler) de bileklikten okunur, `band_samples` ve `band_sleep` tablolarında saklanır; Sağlık sekmesi, geçmiş günler, Sağlık ve Özet widget'ları bu verileri gösterir. Bileklikte verisi olmayan eski günler için Health Connect'te kayıtlı veriler (örneğin Mi Fitness'ın yazdıkları) kullanılır.
- Health Connect seçeneği ayrı olarak duruyor (Samsung ve diğer saatler için). İkisi aynı anda açık olmaz.
- Health Connect'ten her okumada son 7 gün yeniden okunuyor; Mi Fitness'ın geç yazdığı adımlar kaçmıyor. Ayarlar'a "Bileklik verilerini yeniden eşitle" eklendi.
- Health Connect uykusu: üst üste binen ya da iki kez yazılmış uyku kayıtları artık bir kez sayılıyor ve uyku süresine uyanık geçen dakikalar katılmıyor. Bugün kartı, geçmiş günler ve Sağlık özeti aynı hesabı kullanıyor.
- Sağlık sekmesi yeniden düzenlendi: uyku, dinlenme nabzı, SpO₂, stres, egzersiz ve aktivite ayrı kartlarda. Her kartta en üstte son gün (uykuda son gece, evreleriyle), altında 7/30/90 günlük günlük grafik; bir çubuğa dokununca o gün gösterilir. Stres yalnızca doğrudan bağlantıda görünür. `BandPeriod` günlük SpO₂ ve stres taşıyor.
- Ayarlar kartlı gruplara ayrıldı. "Adım kaynağı" iki seçim oldu: telefon (sensör ya da HyperOS kaydı) ve bileklik (kullanma, doğrudan bağlantı, Health Connect). Bileklik bağlıyken en üstte resmi, adı, son eşitleme ve "Yeniden bağlan" tuşu var. Tema, widget ve dil "Görünüm ve dil" altında.
- Bugün sayfasında Paylaş'ın yanına "Eşitle" tuşu: doğrudan bağlantıda bilekliği hemen okur, Health Connect'te son 7 günü yeniden okur.
- SpO₂ artık iki yerden daha okunuyor: elle yapılan ölçümler (bileklikte "manuel ölçüm" dosyası, nabız ve stres de içinde) ve uyku sırasında alınan SpO₂ ve nabız örnekleri. Aynı dakikaya gelen değerler birleştiriliyor, biri diğerini silmiyor.
- Doğrudan bağlantı Xiaomi ailesine genişledi (deneysel, yalnızca Band 8 denendi): şifresiz BLE kullanan eski modeller (Mi Watch Lite, Redmi Watch, Mi Watch Color Sport, Redmi Band, 4C) ve klasik Bluetooth (SPP v1/v2) kullanan yeniler (Band 8 Pro, Band 9/9 Pro, Redmi Watch 4/5, Watch S1 Pro/S3). Model Bluetooth adından tanınır; ikisini de destekleyenlerde önce BLE denenir. Protokol kodu (`XiaomiSession`) bağlantı türünden ayrıldı.
- Huami/Amazfit ailesi de doğrudan bağlanıyor (deneysel): Mi Band 2–6, Amazfit Band/Bip/GTS/GTR/T-Rex/Neo, Zepp E. AES ile kimlik doğrulama, ardından dakikalık adım ve nabız okunur. Veri bileklikte bırakılır; her eşitleme son okunan saatin başından devam eder. Anahtar kurulum ekranında Zepp Life / Amazfit hesabıyla (e-posta ve şifre) giriş yapılarak uygulama içinden alınır; şifre yalnızca Zepp sunucusuna gider, kaydedilmez. Xiaomi hesabıyla açılmış Zepp Life hesaplarında çalışmaz; orada anahtar elle girilir.
- Ayarlar'daki cihaz kartı ve kurulumdaki arama listesi bağlı modele göre ad ve resim gösteriyor (bileklik, kare saat, yuvarlak saat); denenmemiş modellerde "deneysel" yazıyor. Health Connect'te son 7 günde veri yazan saat/bilekliğin adı gösteriliyor.
- Lisans MIT'den AGPL-3.0'a geçti: bileklik bağlantısı Gadgetbridge'in Xiaomi koduna dayanıyor.
- Veritabanı sürümü 6 (yeni `band_hours`, `band_samples`, `band_sleep` tabloları).

## 0.9.6

- Renk paleti tamamlandı: dinamik renk kapalıyken veya Android 12 öncesinde mor tonlar kalmadı, koyu temada dolgulu buton yazıları okunuyor; widget'lar da aynı paleti kullanıyor
- Tüm yazı stillerinde sabit genişlikli rakamlar: sayılar sayarken kaymıyor
- Açılış ekranı arka planı açık/koyu temaya uyuyor (açık temada koyu flaş yok)
- Hedef halkası ve adım sayısı animasyonla doluyor; sekmeler arasında yumuşak geçiş
- Erişilebilirlik: ekran okuyucu halkayı adım, hedef ve yüzdeyle okuyor; su "−" düğmesinin açıklaması var; son 7 gün grafiğinde hedefe ulaşan günlerde ✓
- Arka plan servisi bildirimi yalnızca adım sayısı değişince yeniliyor

## 0.9.5

- GitHub'dan güncelleme indirmeden önce, mağazanın denetimini atladığını söyleyen bir onay sorulur
- F-Droid ve IzzyOnDroid'e hazırlık: mağaza açıklamaları ve ekran görüntüleri (`fastlane/`), APK'da Google'ın bağımlılık bloğu kapatıldı
- README'ye Obtainium rozeti

## 0.9.4

- Su widget'ındaki +250 ml düğmesi artık suyu ekliyor

## 0.9.3

- Uygulamanın yeni adı FitWren: Adım Sayar & Sağlık
- Verilerin, ayarların ve widget'ların aynen duruyor
- Yeni ikon: hedef halkasında yürüyen sarı çalıkuşu

## 0.9.2

- Kuş widget'ında kalan adım artık kısa yazılıyor ve kesilmiyor
- Küçük Bugün widget'ında hedefe ne kadar kaldığını gösteren çubuk
- Yeni widget'lar: su (tek dokunuşla bardak ekleme), sanal rota, haftalık görevler, kilo ve günün özeti
- Widget'larda hedefe ulaşınca renk değişir ve ✓ çıkar; son güncelleme saati görünür
- Widget'a dokununca ilgili sayfa açılır; Ayarlar'dan widget arka planının saydamlığı seçilebilir
- Kuşa dokununca zıplıyor ve kanat çırpıyor, ara sıra göz kırpıyor

## 0.9.1

- Kuş widget'ı: seviye, sonraki seviyeye kalan adım ve seviye atlama
- Uyku ve nabız widget'ında yazılar artık kesilmiyor
- Isı haritasında boş günler ve az adımlı günler daha kolay ayırt ediliyor
- Kuş kartında seviye ve seviye atlama gösteriliyor

## 0.9.0

- Bugün ekranında su takibi: bardak ekle ya da çıkar, kilona göre önerilen günlük hedef. Sağlık sayfasında son 7 günün su grafiği
- İsteğe bağlı su hatırlatması (Ayarlar): 1, 2 ya da 3 saatte bir ne kadar su kaldığını söyler; bildirimden bardak eklenebilir
- Seri jokeri: her ay 2 hak. Hedefi kaçırdığın bir güne joker kullanırsan serin bozulmaz (Bugün ekranı ve Geçmiş)
- Madalyalar artık kalıcı: ilk kazandığın tarih saklanır, hedef değişince kaybolmaz
- Madalyalar sayfasında haftalık görevler: her hafta geçmişine göre seçilen 3 görev
- Bugün ekranında Paylaş düğmesi: günün özeti resim olarak paylaşılır
- İçe aktarma Samsung Health, Mi Fitness, Mi Fit ve Google Fit dışa aktarımlarını (CSV veya zip) da okur
- Üç yeni widget: bugün saat saat, son haftaların ısı haritası, uyku ve nabız
- Telefonun adımları artık saat saat de kaydedilir; HyperOS kaydı kapalıyken de Geçmiş’te saatlik grafik görünür
- Sağlık sayfasında ayrıntılı nabız: gün seçimi, dinlenme/en düşük/ortalama/en yüksek, eksenli grafik, saate dokununca ayrıntı, yaşa göre nabız bölgeleri ve açıklamalar. Ayarlar’a yaş eklendi
- Sanal rota: adımlarınla İstanbul'dan Ankara'ya ya da Camino'da yürü
- Kuş: toplam adımınla büyüyen, ruh hali bugüne göre değişen avatar ve widget'ı

## 0.8.0

Eklenenler
- Sağlık sayfasında uyku evreleri (derin, hafif, REM, uyanık), ortalama yatış ve kalkış saati, kan oksijeni (SpO2), egzersiz türleri ve egzersiz yapılan günler, aktif kalori ve dinlenme nabzının önceki döneme göre değişimi.
- Bugünün saatlik nabız grafiği.
- Kilo kaydı: kilonu Sağlık sayfasından ekle; vücut kitle endeksi, toplam değişim, son ölçümden beri değişim ve grafik. Ayarlar'da isteğe bağlı "Haftalık kilo hatırlatması" (haftanın ilk günü 09:00 civarı).
- Bileklik açıkken haftalık özet bildirimi ortalama dinlenme nabzını ve uykuyu da gösterir.
- Sağlık sayfasında bileklik ya da saat bağlı değilse uyarı ve "Bileklik ve saat kurulumu" ekranı: Health Connect kurulumu, markaya göre (Xiaomi, Samsung, Google/Fitbit, Garmin, Huawei, diğer) ayar yolu, izinler ve son 7 günde Health Connect'e veri yazan uygulamaların listesi; uygulama bildiriyorsa cihazın türü (bileklik, saat) ve modeli de görünür.
- Yeni alt menü: Geçmiş, Sağlık, Bugün (ortada, büyük, açılışta seçili), Madalyalar, Ayarlar. Ayarlar sağ üstteki dişliden alta taşındı.
- Sağlık sayfasında bileklik için "Sağlık özeti": son 7 ya da 30 günün ortalama ve en uzun uykusu, ortalama dinlenme nabzı ve grafiği, toplam ve en uzun egzersiz, bileklik mesafesi. Veriler saklanmaz, her açılışta Health Connect'ten okunur.
- Güncelleme uygulamanın içinden: Ayarlar → "Güncellemeleri kontrol et" yeni sürümün APK'sını GitHub'dan indirir ve Android'in kurulum ekranını açar. İlk seferde Android bu uygulamadan yüklemeye izin ister.

Düzeltilenler
- Uygulama açıkken bileklik adımları dakikada bir okunur (önce 5 dakikada bir). Mi Fitness veriyi gecikmeli yazdığında yeni sayı daha çabuk görünür.

## 0.7.0

Eklenenler
- Bileklik adımları (Ayarlar → "Bileklik adımlarını kullan", varsayılan kapalı): Mi Band gibi bilekliklerin Mi Fitness'ın Health Connect'e yazdığı adımları okunur. Bilekliğin adım yazdığı saatlerde bileklik, diğer saatlerde telefon sayılır. Health Connect'e hiçbir şey yazılmaz.
- Geçmiş'te seçilen gün için bileklik verileri: egzersizler, mesafe, aktif kalori, nabız (7 günlük dinlenme nabzı grafiği) ve uyku. Bu veriler saklanmaz, her seferinde Health Connect'ten okunur.

Düzeltilenler
- Samsung'da uygulama kapalıyken 15 dakikalık okumalar sensöre ulaşamıyordu; artık kısa süreli bir servisle okunuyor, kalıcı bildirim yok.

Not: Veritabanı sürümü yükseldi. 0.7.0'dan sonra 0.6.1'e geri dönülemez (önce CSV dışa aktarın).

## 0.6.1

Eklenenler
- Ayarlar'da "Güncellemeleri kontrol et": GitHub'daki son sürümle karşılaştırır, yeni sürüm varsa indirme sayfasını açar. Yalnızca dokununca çalışır, arka planda kontrol yapılmaz.
- Ayarlar'da GitHub sayfası bağlantısı (kaynak kod, sürümler, hata bildirimi).
- Henüz yayınlanmış sürüm yoksa güncelleme kontrolü bunu ayrıca söyler.

Depo ve derleme
- İmza anahtarı depodan çıkarıldı; APK artık GitHub Secret'larında saklanan yeni bir anahtarla imzalanıyor. Bu sürüme geçerken uygulamayı bir kez kaldırıp kurmak gerekir (önce CSV dışa aktar).
- `v*` etiketi gönderilince APK otomatik derlenip GitHub Releases'te yayınlanıyor.
- Açık kaynak README, ekran görüntüleri ve MIT lisansı.

## 0.6.0

Eklenenler
- Haftalık özet bildirimi: haftanın son günü akşamı haftanın toplamı ve geçen haftayla fark.
- Hedefe yaklaşınca bildirim (günlük hedefin %80'i).
- Geçmiş'te yıllık özet: toplam, günlük ortalama, hedef günleri, en iyi ay ve gün, kazanılan madalyalar.

## 0.5.0

Eklenenler
- Madalyalarda kaç kez kazanıldığı (ör. `5x`).
- Widget'lar telefonun renklerini (Material You) veya uygulamanın temasını kullanıyor.
- Widget'lar boyutlarına göre düzenleniyor: küçültülünce sadeleşir, büyütülünce ayrıntı ekler.
- Yeni widget'lar: Seri ve hafta, Aylık takvim.
- 10 yeni dil: Almanca, İspanyolca, Fransızca, İtalyanca, Portekizce, Rusça, Arapça, Japonca, Çince, Korece.

Düzeltilenler
- Arapçada sağdan sola düzen, Latin rakamlar, her dilde yerel tarih sırası ve birimler.

## 0.4.0

Eklenenler
- Bugün widget'ında hedef halkası.
- Erken kalkan madalyası (08:00'den önce 1.000 adım; HyperOS kaydı açıkken).
- İngilizce dil seçeneği.

Düzeltilenler
- Üst çubuk durum çubuğunun altına alındı; Geçmiş'te ay değişince seçili gün o aya taşınıyor.
- 15 dakikalık arka plan okuması, widget'ların kullandığı WorkManager ile aynı iş numarasını aldığı için hiç çalışmıyordu; ayrı numaraya taşındı.

## 0.3.0

Eklenenler
- Boy ve kilodan mesafe ve kalori tahmini (km veya mil).
- Geçmiş'te seçilen günün saat saat dağılımı ve yürüyüş/koşu ayrımı (HyperOS kaydı açıkken).
- En iyi ay rekoru, hafta başlangıcı seçimi (pazartesi veya pazar).
- İsteğe bağlı bildirimler: hedefe ulaşınca, akşam seri hatırlatması.
- CSV ile dışa ve içe aktarma.

Düzeltilenler
- HyperOS uyarı kartı çıkınca kaynak anahtarı da uyarının altında gösteriliyor.
- Seri hesabında bugünden önceki eksik gün doğru sayılıyor.

## 0.2.0

Eklenenler
- Yeni tasarım: alt menüde Bugün, Geçmiş ve Madalyalar.
- Bugün ekranında hedef halkası, seri ve haftalık ilerleme.
- Geçmiş: aylık takvim, gün ayrıntısı ve kişisel rekorlar.
- Madalyalar ve seviye: günlük adım, seri, haftalık hedef, toplam yol.
- Ayarlanabilir günlük ve haftalık hedef; widget da yeni hedefi gösteriyor.
- Ayarlar: açık, koyu veya sistem teması, telefonun renkleri, adım kaynağı anahtarları ve okuma kaydı.

## 0.1.0

Eklenenler
- İlk sürüm: adım sensöründen okuma, günlük kayıt, Bugün ve 7 günlük tablo widget'ları.
- "Arka planda sürekli say" seçeneği ve marka bazlı pil yardım kartı.
- Xiaomi'de HyperOS adım kaydından okuma; geçmiş günler de içe alınıyor.
- HyperOS kaydı okunamazsa veya ilerlemezse uyarı kartı.

Düzeltilenler
- Arka plan servisinin 60 saniyede bir toplu gelen eski sayaç değerleri, yeni değerlerden sonra gelince adımlar şişiyordu (50 adım 424 görünüyordu). Okumalar artık olay zaman damgasıyla sıralanıyor, telefonun yeniden başlatılması açılış sayacından anlaşılıyor.
- CI derlemeleri sabit bir anahtarla imzalandı ki yeni sürüm eskisinin üstüne kurulabilsin.
