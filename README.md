# ZeroClaw Mobile

**ZeroClaw Mobile, kullanıcının kendi sanal sunucusuna ZeroClaw kurup telefondan yapılandırmasını ve kullanmasını sağlayan Android uygulamasıdır.**

Bu proje yalnızca mevcut ZeroClaw kurulumlarına bağlanan bir chat istemcisi değildir. Uygulamanın temel görevi, kullanıcının kendi VM/VPS makinesine SSH ile bağlanmak, ZeroClaw kurulumunu gerçekleştirmek, kurulum sırasında gereken ayarları mobil arayüzden toplamak ve sistemi çalışır hâle getirmektir.

> Android uygulamasının Phase 1 temeli geliştirilmektedir. İlk Compose ekranları yalnızca arayüz ve yerel doğrulama içerir; henüz SSH bağlantısı, ZeroClaw kurulumu veya Gateway istemcisi yoktur.

## Android uygulama temeli

Proje Kotlin, Jetpack Compose ve Material 3 ile modüler bir Android uygulamasına geçmektedir. Welcome, SSH bilgi girişi, kurulum özeti, provider yapılandırma placeholder'ı, chat, sessions/tasks ve server ekranları gezinilebilir; hiçbir sunucu işlemi başarılıymış gibi gösterilmez. SSH ve API anahtarı alanları bu aşamada kalıcı olarak saklanmaz.

Temiz checkout'ta debug APK oluşturmak için:

```powershell
.\gradlew.bat assembleDebug
.\gradlew.bat check
.\gradlew.bat lint
```

GitHub Actions aynı doğrulamaları GitHub-hosted Android/JDK ortamında çalıştırır ve debug APK'yı artifact olarak saklar. Üretim imzalama ve yayınlama bu aşamanın dışındadır. Modül ve Phase 2 kapsamı için [Phase 1 uygulama notlarına](docs/PHASE_1_IMPLEMENTATION.md) bakın.

## Ürünün doğru tanımı

Kullanıcı Google Play'den veya APK olarak uygulamayı indirir. İlk açılışta bir kurulum sihirbazı başlar:

1. Kullanıcı kendi sanal bilgisayarının SSH bağlantı bilgilerini girer.
2. Uygulama SSH bağlantısını test eder ve sunucuyu tanır.
3. Uygulama sunucuda ZeroClaw için gerekli ortamı kontrol eder.
4. Kullanıcıya kurulacak bileşenleri ve yapılacak değişiklikleri gösterir.
5. Onaydan sonra ZeroClaw, SSH üzerinden kullanıcının VM'sine kurulur.
6. ZeroClaw'ın ihtiyaç duyduğu sağlayıcı/model/API anahtarı ve diğer yapılandırmalar uygulama ekranlarından sorulur.
7. Uygulama bu bilgileri güvenli biçimde sunucuya aktarır, ZeroClaw yapılandırmasını oluşturur ve servis/gateway'i başlatır.
8. Sağlık kontrolü ve bağlantı testi başarılı olunca kullanıcı uygulamanın ana ekranına geçer.
9. Kullanıcı artık telefondan kendi ZeroClaw agent'ıyla sohbet eder, görevlerini izler ve yönetir.

**Önemli:** ZeroClaw'ın çalışacağı makine OpenAI'a veya uygulama sahibine ait değildir; her kullanıcı kendi VM/VPS bilgisayarını sağlar. Uygulama kullanıcının verdiği SSH erişimiyle o makineyi hazırlar.

## Kurulum sihirbazı — ürünün merkezi

### 1. SSH bağlantı ekranı

Kullanıcıdan şu bilgiler alınır:

- Sunucu IP adresi veya hostname
- SSH portu (varsayılan 22)
- Linux kullanıcı adı
- Kimlik doğrulama: parola veya kullanıcının sağladığı private key
- Gerekirse SSH key passphrase
- İsteğe bağlı bağlantı profili adı

İlk bağlantıda sunucunun SSH host-key fingerprint'i gösterilir. Kullanıcı doğrulamadan bağlantı güvenilir olarak kaydedilmez. Parola/private key Android Keystore destekli şifreli depolamada tutulur. Gizli bilgiler loglanmaz.

### 2. Sunucu ön kontrolü

SSH üzerinden salt-okunur kontroller yapılır:

- İşletim sistemi ve mimari
- Kullanıcının sudo yetkisi
- CPU/RAM/disk uygunluğu
- Gerekli temel paketler ve araçlar
- Mevcut ZeroClaw kurulumu ve sürümü
- Mevcut servis/config dosyaları ve port çakışmaları
- Ağ erişimi ve indirme kaynaklarına erişim

Uygulama kullanıcının mevcut dosyalarını veya servislerini izinsiz değiştirmez. Yetersiz disk, yetki veya uyumsuz OS varsa nedenini ve çözümünü açıkça gösterir.

### 3. Kurulum planı ve onay

Uygulama sunucuya uygulanacak adımları kullanıcıya gösterir. Kurulum idempotent olmalıdır: tekrar çalıştırıldığında var olan sağlıklı kurulumu bozmamalıdır.

- Gerekli paketlerin kurulması
- ZeroClaw'ın resmi/güvenilir kaynaktan kurulması
- Ayrı servis kullanıcısı ve gerekli dizinlerin hazırlanması
- Konfigürasyonun oluşturulması
- systemd servisinin kurulması/başlatılması
- Gateway'in güvenli şekilde loopback üzerinde dinlemesi
- Mobil uygulamanın erişimi için SSH tüneli veya kullanıcının seçtiği güvenli bağlantı yöntemi

Herhangi bir mevcut ZeroClaw kurulumu bulunursa varsayılan davranış yeniden kurmak değil, mevcut kurulumu tanımak ve kullanıcıya yükseltme/yeniden yapılandırma seçeneklerini sunmaktır.

### 4. ZeroClaw yapılandırma ekranları

Kurulumdan sonra uygulama, ZeroClaw'ın gerçek sürümünün desteklediği yapılandırma alanlarını adım adım sorar. Örnek alanlar:

- AI sağlayıcısı (provider)
- Model
- API endpoint/base URL (gerekiyorsa)
- API key veya sağlayıcı kimlik bilgisi
- Agent adı/alias ve çalışma dizini
- Gateway erişim/eşleştirme ayarları
- İsteğe bağlı araçlar ve entegrasyonlar

Bu liste sabit ve varsayımsal kabul edilmemelidir. Kurulu ZeroClaw sürümünün şeması ve resmi yapılandırma seçenekleri keşfedilmeli; yalnızca desteklenen alanlar gösterilmelidir. Sağlayıcı/model seçimi arayüzden yapılmalı, gizli anahtarlar maskeli girişlerle alınmalıdır.

Kullanıcı bilgileri girdikten sonra uygulama:
1. Girdileri doğrular.
2. Gerekli yapılandırmayı sunucu tarafında güvenli biçimde üretir.
3. Eski config varsa yedekler.
4. Yeni config'i atomik şekilde uygular.
5. Dosya izinlerini kısıtlar.
6. ZeroClaw servisini yeniden başlatır.
7. Sağlık ve model/provider bağlantı testlerini gösterir.

API key'ler APK'ya, Git deposuna, analytics/crash loglarına veya normal uygulama loglarına yazılmaz. Secret'lar yalnızca kullanıcının VM'sinde uygun dosya izinleriyle tutulur; Android'deki geçici kopyalar işlem bitince bellekten temizlenir.

## Ana uygulama — kurulumdan sonraki kullanım

- **Chat:** ZeroClaw agent ile WebSocket üzerinden sohbet.
- **Görevler:** Aktif ve geçmiş oturumları görme.
- **Canlı aktivite:** Tool çağrıları, sonuçlar, onay istekleri, hata ve tamamlanma olayları.
- **Stop:** Aktif agent çalışmasını gerçek ZeroClaw abort mekanizmasıyla durdurma.
- **Sunucu:** Bağlantı durumu, ZeroClaw sürümü, servis/gateway sağlık durumu.
- **Ayarlar:** SSH profili, provider/model yapılandırması, agent ve cihaz eşleştirmesi.

Genel amaçlı SSH terminali bu uygulamanın ana ürünü değildir. SSH, kurulum, bakım ve güvenli tünel için kullanılan arka plan bağlantı katmanıdır.

## Bağlantı mimarisi

İlk sürümün temel yolu SSH'tır:

Android App → SSH → Kullanıcının VM/VPS → ZeroClaw Gateway (loopback)

- SSH tüneli, Gateway'e güvenli erişim sağlar.
- Gateway portu varsayılan olarak internete açık bırakılmaz.
- ZeroClaw pairing/authentication mekanizması korunur.
- İleride kullanıcı isterse mevcut Cloudflare Tunnel bağlantısı alternatif taşıma yöntemi olabilir; ancak ilk kurulum SSH ile yapılır.

## Teknoloji

- Android: Kotlin + Jetpack Compose + Material 3
- SSH: Android uyumlu SSH istemcisi, host-key pinning
- ZeroClaw: Resmî kurulum yöntemi, sürüm keşfi, Gateway REST + WebSocket
- Güvenli depolama: Android Keystore destekli şifreleme
- Sunucu servisi: ZeroClaw'ın kendi systemd/gateway altyapısı; ilave broker ancak gerçek ihtiyaç kanıtlanırsa
- CI: Android build/test işlemleri GitHub Actions hosted runner üzerinde

## Güvenlik ilkeleri

- Kullanıcı kendi VM/VPS sunucusunu ve SSH erişimini sağlar.
- SSH host key ilk bağlantıda doğrulanır; değişiklik sessizce kabul edilmez.
- SSH parolası/private key ve pairing token güvenli depolanır.
- Provider API key yalnızca kullanıcının kendi sunucusuna aktarılır ve orada kısıtlı izinlerle saklanır.
- Secret'lar Git'e, APK'ya veya loglara girmez.
- Kurulum öncesi backup, plan ve kullanıcı onayı gerekir.
- Gateway public interface'e açılmaz; varsayılan erişim SSH port-forward'dır.
- Kullanıcının mevcut servisleri/config'i izinsiz değiştirilmez.
- Uygulama kurulum, yapılandırma ve kaldırma adımlarını şeffaf biçimde raporlar.

## Repo yapısı — mevcut

```
app/                       # Android uygulama ve navigation
core/model/                # Domain modelleri
core/common/               # Tip sonucu ve SSH form doğrulama
core/designsystem/         # Tema ve yeniden kullanılabilir bileşenler
core/navigation/           # Rota tanımları ve navigasyon öğeleri
core/security/             # Keystore destekli şifreli gizli bilgi saklama
core/ssh/                  # SSH bağlantısı, komut, SFTP ve port-forward
feature/onboarding/        # SSH bağlantı formu ve gerçek SSH akışı
feature/setup/             # Sunucu ön kontrolü ve kurulum sihirbazı (yakında)
feature/configuration/     # Provider/model/API key yapılandırması (yakında)
feature/chat/              # Agent sohbeti (yakında)
feature/tasks/             # Oturum ve görev takibi (yakında)
feature/server/            # Servis durumu ve bakım (yakında)
docs/                      # Mimari ve güvenlik belgeleri
.github/workflows/         # Android CI/release
```

## Yol haritası

### Phase 0 — Kurulum sözleşmesi ve güvenlik
- Resmî ZeroClaw kurulum yöntemini ve config şemasını doğrula.
- SSH kütüphanesini ve host-key doğrulamasını seç.
- OS/architecture/sudo/disk preflight tasarla.
- Desteklenen provider/model/config alanlarını sürüm bazlı keşfet.

### Phase 1 — Android temel uygulama
- Kotlin/Compose proje iskeleti, navigation, tema ve CI.
- SSH profili, güvenli kimlik bilgisi saklama.
- Bağlantı testi ve host-key onayı.

### Phase 2 — SSH bağlantı altyapısı (tamamlandı)
- `com.hierynomus:sshj:0.37.0` SSH istemcisi (şifre ve private-key kimlik doğrulama).
- SSH host-key SHA-256 parmak izi görüntüleme, onay ve pinleme.
- Değişen host-key reddedildi (MITM koruması).
- Android Keystore destekli şifreli credential saklama.
- Komut çalıştırma, SFTP dosya transferi, yerel port forwarding.
- Bağlantı durumu akışı (StateFlow), kaynak temizleme.

### Phase 3 — SSH kurulum motoru (yakında)
- Salt-okunur preflight.
- Kullanıcıya kurulum planı ve değişecek dosyaları gösterme.
- Onay, backup, idempotent install, verify ve rollback.
- ZeroClaw systemd/gateway başlatma.

### Phase 3 — Uygulama içinden ZeroClaw yapılandırması
- Provider/model seçimi.
- API key ve diğer gerekli ayarlar.
- Gerçek config şemasına göre doğrulama.
- Güvenli config yazımı, servis restart ve bağlantı testi.

### Phase 4 — Agent kullanımı
- Pairing ve SSH tunnel üzerinden Gateway bağlantısı.
- WebSocket chat, geçmiş oturumlar, streaming.
- Tool activity, approval ve gerçek Stop.

### Phase 5 — Test ve yayın
- İzole Linux test VM üzerinde kurulum testleri.
- Hatalı bağlantı, düşük disk, sudo yok, mevcut kurulum, upgrade ve rollback testleri.
- Android CI, imzalı APK ve gerçek cihaz testi.

## MVP kabul kriterleri

- [ ] Kullanıcı APK'yı kurup ilk açılışta SSH bilgilerini girebilir.
- [ ] Host key fingerprint onaylanır ve bağlantı güvenli kurulur.
- [ ] Uygulama Linux VM'yi tanır ve preflight raporu verir.
- [ ] Kurulum planı kullanıcıya gösterilir ve onay alınır.
- [ ] ZeroClaw SSH üzerinden VM'ye kurulur veya mevcut kurulum güvenle tanınır.
- [ ] Provider/model/API key uygulama ekranlarından yapılandırılır.
- [ ] Config backup, doğrulama, güvenli yazım ve servis restart çalışır.
- [ ] Gateway public internete açılmadan SSH tüneli üzerinden erişilir.
- [ ] Kullanıcı agent ile sohbet eder, geçmişi görür ve çalışan görevi durdurabilir.
- [ ] Hata durumunda açıklayıcı hata ve rollback/onarım yolu sunulur.
- [ ] Temiz test VM ve gerçek Android cihaz testleri tamamlanır.

## Geliştirme belgeleri

- [Teknik mimari](docs/ARCHITECTURE.md)
- [Kurulum ve yapılandırma güvenliği](docs/INSTALLER_AND_CONFIGURATION.md)
- [ZeroClaw uygulama geliştirme promptu](docs/ZEROCLAW_IMPLEMENTATION_PROMPT.md)
- [Kodlama ajanı kuralları](AGENTS.md)

## Kaynaklar

- ZeroClaw upstream: https://github.com/zeroclaw-labs/zeroclaw
- ZeroClaw installation docs: https://github.com/zeroclaw-labs/zeroclaw
- ZeroClaw config reference: https://github.com/zeroclaw-labs/zeroclaw
- DYSSH SSH/gateway kodu yalnızca teknik referanstır: https://github.com/dincer552/dyssh

## Lisans

Lisans henüz seçilmedi.
