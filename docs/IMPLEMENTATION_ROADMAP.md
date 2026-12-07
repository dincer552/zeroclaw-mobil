# ZeroClaw Mobile — Ürün ve Uygulama Planı

## Ürün kararı

ZeroClaw Mobile, kullanıcının kendi VM/VPS sunucusuna SSH üzerinden ZeroClaw kuran, ilk yapılandırmayı telefon arayüzünden tamamlatan, ardından ZeroClaw agent'ını WebSocket ile kullandıran Android uygulamasıdır. Son aşamada kullanıcı kendi GitHub hesabını/GitHub App kurulumunu uygulamaya bağlayıp seçtiği depolarda görev çalıştırabilir.

Referans uygulama: https://github.com/dincer552/dyssh

DYSSH'den yararlanılacak teknik parçalar:
- SSH bağlantı profilleri, parola/private-key kimlik doğrulama.
- Android Keystore destekli şifreli gizli bilgi saklama.
- SSH host-key fingerprint doğrulama/pinning.
- SSH komut/SFTP/port-forward altyapısı.
- ZeroClaw pairing ve Gateway REST/WebSocket istemcisi.
- Chat akışı, oturumlar, canlı olaylar ve abort davranışı.

DYSSH'nin terminal, Cloudflare'a özel bağlantı, VM dashboard ve kendi ürün güncelleme davranışları doğrudan kopyalanmayacak. Kod taşınmadan önce lisans, modül sınırları ve bağımlılıklar incelenecek; ortak kod mümkünse bağımsız modül olarak çıkarılacak veya temiz biçimde yeniden uygulanacak.

## Ürün akışı

1. APK indirilir ve açılır.
2. Kullanıcı kendi VM/VPS SSH bilgilerini girer.
3. Host fingerprint doğrulanır ve SSH bağlantısı test edilir.
4. Salt-okunur preflight yapılır.
5. Kurulum planı ve değişiklik listesi gösterilir; kullanıcı onay verir.
6. ZeroClaw sunucuya kurulur veya var olan kurulum güvenle tanınır.
7. Uygulama içinden provider, model, API key ve ZeroClaw sürümünün desteklediği diğer ayarlar alınır.
8. Yapılandırma yedeklenir, güvenli yazılır, doğrulanır ve servis başlatılır.
9. Pairing ve SSH local port-forward tamamlanır.
10. DYSSH Zero AI penceresinden esinlenen sohbet/görev ekranı açılır.
11. Sonraki aşamada GitHub hesabı/app bağlantısı yapılır; repo seçimi ve agent görevleri açılır.

## Aşama 0 — Kaynak kod ve protokol keşfi

Amaç: Kodlamadan önce DYSSH'deki gerçek çalışan akışları tespit etmek.

- DYSSH Zero AI ekranı, ViewModel, repository ve WebSocket istemcisini bul.
- Pairing'in SSH üzerinden nasıl başlatıldığını, token'ın nasıl saklandığını incele.
- WebSocket mesaj tiplerini, session/history, streaming, tool event, approval ve abort akışlarını belgele.
- SSH profil, host-key, key import, Keystore ve port-forward kodunu belirle.
- İlgili lisansları ve taşınabilir modülleri incele.
- ZeroClaw güncel sürümünün install/config/Gateway protokolünü upstream kaynaklarından doğrula.
- Çıktı: `docs/DYSSH_REUSE_AUDIT.md`, `docs/ZEROCLAW_COMPATIBILITY.md`, protokol fixture'ları ve karar kayıtları.

Kabul: Önemli her entegrasyon için kaynak dosya, davranış, taşınabilirlik ve test notu vardır. Varsayılan veya tahmini API kullanılmaz.


## Aşama 0.5 — Yerel test ortamı: Windows + WSL Ubuntu 24.04

Kullanıcının hazırladığı temiz Ubuntu-24.04 WSL dağıtımı ilk geliştirme ve hızlı installer denemeleri için kullanılacak. WSL2, Linux sanal makine ortamı sağlar ancak Windows host kaynaklarını ve çekirdeğini paylaşır; bağımsız bulut VM değildir. Bu nedenle ilk test ortamıdır, son kabul ortamının yerine geçmez.

### Şu an gözlenen kaynaklar

Paylaşılan terminal çıktısına göre .wslconfig düzeltmesinden sonra:
- Dağıtım: Ubuntu-24.04
- Görünen RAM: yaklaşık 1.9 GiB
- Swap: 1.0 GiB
- CPU: 1 vCPU (nproc çıktısı)
- Önceki oturumda yaklaşık 3.8 GiB RAM ve 8 CPU görünüyordu.
- İlk açılışta .wslconfig parse uyarısı vardı; dosya düzenlenip wsl --shutdown çalıştırıldıktan sonra uyarı kayboldu.

Bu çıktılar WSL2 sürümünü veya systemd durumunu tek başına kanıtlamaz. Önce doğrula.

Windows PowerShell:
```powershell
wsl --version
wsl -l -v
Get-Content "$env:USERPROFILE\.wslconfig"
```

Ubuntu:
```bash
uname -a
cat /etc/os-release
free -h
nproc
systemctl is-system-running
ps -p 1 -o comm=
df -h /
```

- wsl -l -v çıktısında Ubuntu-24.04 için VERSION 2 doğrulanmalı.
- PID 1 ve systemctl ile systemd durumu belirlenmeli.
- systemd gerekiyorsa ve kapalıysa /etc/wsl.conf dosyasına [boot] ve systemd=true eklenmeli; ardından Windows tarafında wsl --shutdown çalıştırılmalı.
- 1 CPU ve 1.9 GiB RAM küçük testler için yeterli olabilir; eşzamanlı Android build ve agent çalıştırma ağır olabilir. Windows host RAM miktarı bilinmeden .wslconfig için daha yüksek kesin limit belirlenmemeli.

### WSL üzerinde yapılacak testler

1. Temiz checkout ve Linux preflight komutları.
2. OS, architecture, sudo, disk, RAM, package manager ve network tespiti.
3. Installer'ın salt-okunur modda rapor üretmesi.
4. ZeroClaw kurulum komutları ve bağımlılıklarının keşfi.
5. systemd unit, servis start/stop/status ve config doğrulaması; yalnızca systemd düzgün çalışıyorsa.
6. SSH server kurulumu ve Windows/Android cihazdan erişilebilirlik testi.
7. SSH local port forwarding ve Gateway WebSocket bağlantısı.
8. Hatalı config, yarıda kesilme, idempotency ve rollback senaryoları.

### WSL sınırları

- WSL'de başarılı kurulum, gerçek Ubuntu VM/VPS üzerinde başarılı kurulum garantisi değildir.
- WSL ağ/NAT, systemd, servis açılışı ve reboot davranışları gerçek VPS'den farklı olabilir.
- Windows host'tan WSL SSH erişimi ayrıca doğrulanmalı; localhost/port forwarding varsayılmamalı.
- WSL, internet üzerinden erişilen SSH senaryosunun son testi değildir.
- Son installer kabulü bağımsız, disposable Ubuntu VM üzerinde yapılmalıdır.

**Kabul:** WSL sürümü, systemd durumu, kaynak limitleri ve SSH erişim yolu kayıt altına alınmış; preflight ve temel installer testleri tekrarlanabilir biçimde çalışmıştır.

## Aşama 1 — Android proje temeli ve tasarım sistemi

- Kotlin + Jetpack Compose + Material 3 projesi.
- Paket: `com.dincer552.zeroclawmobile` (uygunluğu doğrula).
- `app`, `core` domain/common/designsystem/navigation/security ve onboarding/setup/configuration/chat/tasks/server feature katmanları.
- Navigation, ViewModel, coroutine/Flow ve SSH girişi için yerel doğrulama.
- Basit, küçük ve okunabilir tipografi; DYSSH Zero AI sohbet düzenini başlangıç görsel referansı al, kodunu kopyalama.
- Açık/koyu tema, boş ve bağlantı yok durumları; ağ/SSH veya sahte başarı yok.
- GitHub Actions: build, lint, unit test ve debug APK artifact.
- Secret, PEM, keystore ve local.properties ignore kuralları.

Phase 1'de secure storage yalnızca sözleşmedir; gerçek Keystore uygulaması, SSH profili saklama ve bağlantı testi Phase 2'ye aittir.

Kabul: Temiz checkout ile debug APK CI üzerinde üretilir; ekranlar sahte başarı göstermeden gezinilebilir. Gerçek build/CI kanıtı olmadan aşama tamamlandı sayılmaz.

## Aşama 2 — SSH onboarding ve güvenli bağlantı (tamamlandı)

- SSH profili doğrulandı ve güvenli şekilde kaydedildi (Android Keystore AES-256-GCM).
- Host/IP, port, kullanıcı adı, parola kimlik doğrulaması.
- `com.hierynomus:sshj:0.37.0` ile gerçek SSH bağlantısı.
- Host SHA-256 parmak izi ilk bağlantıda gösterilir, kullanıcı onayıyla pinlenir.
- Değişen host key bağlantıyı engeller (MITM koruması).
- Komut çalıştırma, SFTP dosya transferi, yerel port forwarding.
- Bağlantı durumu `StateFlow` ile takip edilir.
- Gizli bilgi hiçbir log/analytics/crash çıktısına yazılmaz.

Kabul: JVM unit testleri geçti (host key fingerprint formatı, SHA-256 test vektörleri, SSH form doğrulama). Gerçek SSH sunucusu entegrasyon testleri sonraki adıma bırakıldı.

## Aşama 3 — Preflight ve ZeroClaw kurulum motoru

- İlk desteklenen Linux dağıtım/sürüm/CPU matrisini açıkça sınırla.
- OS, mimari, sudo, disk/RAM, paket yöneticisi, ağ ve port kontrolü.
- Mevcut ZeroClaw binary, sürüm, config, servis ve veri dizinlerini tespit et.
- Salt-okunur preflight sonrası tam değişiklik/komut planını göster.
- Açık kullanıcı onayı olmadan yazma/değişiklik yapma.
- Resmî upstream kurulum kaynağı, sürüm sabitleme ve checksum/signature doğrulaması.
- Yedekleme, idempotent kurulum, systemd, servis kullanıcısı ve rollback.
- Gateway loopback üzerinde kalır; firewall/NSG/Cloudflare ayarı otomatik değiştirilmez.
- Mevcut sağlıklı kurulum varsayılan olarak benimsenir; otomatik silinmez/üzerine yazılmaz.

Kabul: Disposable Ubuntu VM'de temiz kurulum, yarıda kesilme, tekrar çalıştırma, düşük disk, sudo yok ve rollback senaryoları geçer.

## Aşama 4 — Uygulama içi ZeroClaw yapılandırma sihirbazı

- Kurulu sürümün config schema/provider/model seçeneklerini keşfet.
- Sadece o sürümün desteklediği alanları göster.
- Provider, model, endpoint ve API key alanları.
- Maskeli secret girişi.
- Secret SSH üzerinden komut argümanı veya shell history kullanmadan aktarılır.
- Config yedeklenir, atomik yazılır ve minimum izinle korunur.
- Resmî config validation çalışır; geçmeden servis restart edilmez.
- Health/provider bağlantı testi ve düzeltme akışı.

Kabul: Hatalı config servisi bozmaz; eski config geri alınabilir; API key loglarda görünmez.

## Aşama 5 — Zero AI ana ekranı ve WebSocket

DYSSH'deki Zero AI penceresi görsel/etkileşim başlangıç noktasıdır; yeni uygulamanın domain katmanına uygun şekilde uyarlanır.

- SSH tüneli üzerinden loopback Gateway'e bağlan.
- Pairing ve token saklama.
- Gateway REST: health/status, sessions, messages/history, running sessions.
- WebSocket streaming ve reconnect.
- Tool activity, approval request/response ve hata olayları.
- Gerçek abort endpoint'i ile Stop.
- Oturumlar arasında event karışmasını önle.
- Bağlantı kaybı ve Android background/foreground davranışları.
- Kullanıcıya bağlantı durumu, ZeroClaw sürümü ve kurulu sunucu profili göster.

Kabul: Agent yanıtı canlı akar; uygulama kapanıp açılınca oturum geçmişi gelir; Stop gerçekten aktif işi durdurur; tünel kopunca kontrollü bağlanır.

## Aşama 6 — GitHub entegrasyonu (ürünün ikinci büyük dikeyi)

Amaç: Kullanıcı GitHub depolarını uygulamaya bağlar ve ZeroClaw agent'a repo bağlamında yazılım görevleri verir.

### Önerilen bağlantı modeli
- Uygulamada “GitHub'ı bağla” akışı başlar.
- Kullanıcı GitHub App kurulum sayfasına yönlendirilir ve kendi hesabında/organizasyonunda App'i kurar.
- Sadece seçilen repository'lere erişim verilir (All repositories varsayılanı önerilmez).
- Uygulama backend/VM ile güvenli bir callback veya uygulama içi tamamlanma akışıyla installation bilgisini eşleştirir.
- App private key mobil APK'ya konmaz. Private key yalnızca VM'de veya kontrol edilen güvenli backend'de saklanır; mümkünse GitHub App credential'ı ayrı secret store ile korunur.
- Sunucu kısa ömürlü installation access token üretir; token süre aşımında yenilenir.
- Repo listesi, branch, dosya arama/okuma, commit, branch, PR, Actions run ve logları yetki kapsamına göre sunulur.
- Agent görev başlatmadan önce repo/branch ve hedefi onaylatır.
- Değişiklikleri feature branch'e yapar; testleri çalıştırır; diff ve sonuçları gösterir; PR açar.
- Main'e doğrudan push/merge, force-push, release yayınlama veya tehlikeli workflow çalıştırma ayrıca açık kullanıcı onayı gerektirir.

### GitHub App ayarları
Ekran görüntüsünde görünen ZeroClaw Mobil GitHub App kaydı bu modül için kullanılacak. App ID ve Client ID gizli anahtar değildir; Private Key (.pem) ve Client Secret gibi sırlar kesinlikle APK'ya veya Git'e konmaz. Kurulumdan önce şu değerler/izinler kontrol edilir:
- Callback URL ve Setup URL (uygulamanın gerçek HTTPS backend/callback mimarisi kararlaştırıldıktan sonra doldurulur).
- Webhook: MVP polling tabanlı ise kapalı; webhook tabanlı event gerekiyorsa imza doğrulama ve HTTPS endpoint hazırlandıktan sonra açılır.
- Repository permissions: başlangıç için Metadata read-only, Contents read/write (branch commit PR üretimi gerekiyorsa), Pull requests read/write; Actions read-only yalnızca workflow/run/log görünümü isteniyorsa. Issues/Checks/Workflows izinleri yalnızca somut özellik gerektiriyorsa eklenir.
- Events ve user authorization scopes yalnızca seçilen akış gerektiriyorsa açılır.
- “Only select repositories” önerilir.
- GitHub App private key üretilir ve güvenli sunucu tarafında saklanır.
- User OAuth login ile App installation authorization birbirine karıştırılmaz; ayrı akışlar olarak tasarlanır.

### GitHub fazları
6A: Kullanıcı GitHub bağlantısı ve installation state.
6B: Seçilen repo/branch listeleme, read-only repository explorer.
6C: Agent task context'e repo/branch aktarımı.
6D: Feature branch üzerinde dosya değişikliği, diff ve test.
6E: PR oluşturma, Actions durum/logları ve PR takip.
6F: Kullanıcı onayıyla release/publish işlemleri.

Kabul: Kullanıcı sadece izin verdiği depoları görebilir; agent sadece seçili repo/branch'te çalışır; her değişiklik diff ile görünür; kritik yazma/merge/release aksiyonları onaylıdır.

## Aşama 7 — Sertleştirme, test ve yayın

- Disposable VM matrisinde installer testleri.
- Android unit/integration/UI testleri.
- Gerçek Redmi Note 12 Pro Plus 5G ve en az bir farklı Android cihaz testleri.
- Kesilen SSH, yanlış host key, bozuk config, geçersiz API key, WS reconnect, abort.
- GitHub App installation/token expiry/revocation/repo permission testleri.
- GitHub Actions release pipeline.
- ZeroClaw Mobile için AYRI Android signing identity; DYSSH signing key'i tekrar kullanılmaz.
- APK SHA-256, package/version, apksigner doğrulaması ve release artifact doğrulaması.
- Release notları ve kullanıcıya geri alma/yedekleme bilgisi.

Kabul: CI başarılı, imzalı APK doğrulanmış, disposable VM kurulumu ve gerçek cihaz akışı raporlanmış.

## Mimari modüller

```
app/
core/model/
core/ssh/
core/security/
core/installer/
core/zeroclaw/
core/github/
feature/onboarding/
feature/setup/
feature/configuration/
feature/chat/
feature/tasks/
feature/server/
feature/github/
docs/
.github/workflows/
```

## Öncelik ve kapsam disiplini

Önce Aşama 0–5 tamamlanır: APK → SSH → preflight → kurulum → uygulama içi ZeroClaw config → Zero AI/WebSocket. GitHub entegrasyonu Aşama 6 olarak bu çalışan dikey akışın üstüne eklenir. Aynı sprintte installer, WebSocket ve GitHub App'i birlikte başlatma; test edilmesi zor ve hata ayıklaması karmaşık bir sistem oluşur.

## Çalışma kuralları

- Küçük feature branch'leri ve PR'lar; her aşama CI yeşil olmadan ana dala alınmaz.
- Kullanıcının production VM'sinde yıkıcı test yapılmaz.
- WSL ilk geliştirme/test ortamıdır; son installer kabulü bağımsız disposable Ubuntu VM üzerinde yapılır.
- Gerçek test edilmeyen özellik tamamlandı diye raporlanmaz.
- App private key, SSH credential, provider key ve signing key asla Git'e/APK'ya/loga yazılmaz.
- Her milestone raporunda dosyalar, commit, PR, test, CI run, APK ve cihaz testi ayrı ayrı belirtilir.
- Her aşamanın sonunda README ve bu plan güncellenir.
