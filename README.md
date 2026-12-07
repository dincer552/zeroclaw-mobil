# ZeroClaw Mobile

**Kişisel Android ZeroClaw agent kontrol merkezi.** Bu proje, kullanıcının kendi ZeroClaw kurulumuna telefondan güvenli biçimde bağlanmasını, sohbet/görev yönetmesini ve GitHub App entegrasyonuyla yazılım geliştirme işlerini takip etmesini sağlar.

> Bu depo yeni başlatılmıştır. İlk commit dokümantasyon, mimari kararlar ve uygulama yol haritasını oluşturur; henüz yayınlanmış/çalışır bir APK değildir.

## Ürün hedefi

ZeroClaw Mobile, DYSSH'nin kopyası veya genel amaçlı SSH terminali değildir. Yalnızca ZeroClaw agent deneyimine odaklanan, ayrı paket kimliği ve ayrı kod tabanı olan bir Android uygulamasıdır.

**Ana kullanım:** Telefonu aç → SSH veya Cloudflare Tunnel ile mevcut VM'ye bağlan → ZeroClaw kurulumunu keşfet/eşleştir → agent ile sohbet et → canlı araç işlemlerini izle → gerekirse görevi durdur → GitHub App üzerinden repo ve Actions işlemlerini yönet.

## Kapsam

### MVP — ilk sürümde mutlaka olacaklar

1. **Bağlantı sihirbazı:** Cloudflare Tunnel (HTTPS/WSS) veya doğrudan SSH + yerel port yönlendirme. Host, port, kullanıcı ve kimlik doğrulama ayarları; bağlantı testi; SSH host-key fingerprint onayı.
2. **Güvenli ZeroClaw eşleştirmesi:** Mevcut kurulumun ve sürümün salt-okunur keşfi; desteklenen gateway adresi/agent alias tespiti; tek kullanımlık pairing code ile cihaz eşleştirme; token'ı Android Keystore ile koruma.
3. **Agent sohbeti:** Oturum/task listesi, konuşma geçmişi, streaming yanıt, yeni sohbet, oturum değiştirme ve görsel ekleri için genişletilebilir arayüz.
4. **Canlı çalışma görünümü:** Thinking, tool-call, tool-result, approval-request, completion ve error olaylarını aynı sohbet içinde gösterme. Son olaylar ve görev durumu anlık güncellenir.
5. **Gerçek Stop/Cancel:** Aktif oturum için ZeroClaw'ın desteklediği abort işlemini çağırma; yalnızca UI'da busy durumunu kapatmakla yetinmeme.
6. **GitHub App entegrasyonu:** Kurulu GitHub App installation'ı üzerinden yetkili depoları listeleme, repo/dosya inceleme, değişiklik hazırlama, commit/push ve PR akışı için güvenli backend broker'ı.
7. **GitHub Actions ve Release:** Workflow run'ları, job/step durumları, hata logları, artifact ve release durumunu gösterme. Rerun, commit/push ve release yayınlama gibi yazma işlemleri kullanıcı onayı ister.
8. **Bağlantı/agent ayarları:** Birden fazla sunucu profili, agent alias seçimi, bağlantı yöntemi, yeniden bağlanma ve cihaz eşleştirmesini kaldırma.

### Sonraki sürümler

- Çoklu agent/workspace seçimi ve agent bazlı oturum filtreleme.
- Araç onaylarını (approval request) mobil ekrandan kabul/ret.
- Bildirimler: görev tamamlandı, onay bekliyor, hata oluştu.
- Dosya değişiklikleri için diff görünümü ve güvenli inceleme.
- İsteğe bağlı sesli giriş; önce metin/iş akışı güvenilirliği tamamlanır.

## Kapsam dışı

- VM maliyeti, CPU/RAM/disk grafikleri veya Azure kaynak yönetimi.
- Genel amaçlı SSH terminali ve DYSSH'nin terminal özellikleri.
- TV kumandası, My App Store, Hattrick ve ilgisiz sistem araçları.
- ZeroClaw gateway portunu internete doğrudan açmak.
- APK içine GitHub App private key, GitHub installation token, SSH private key veya sunucu parolası gömmek.

## Platform ve teknoloji

- **Android:** Native Kotlin + Jetpack Compose; telefon öncelikli, kompakt ve okunaklı karanlık tema.
- **Minimum Android:** API 26 hedefi başlangıç varsayımıdır; gerçek bağımlılık uyumluluğu ilk CI aşamasında doğrulanacak.
- **Ağ:** HTTPS/WSS için OkHttp; retry/backoff, heartbeat, ağ değişimi ve session izolasyonu.
- **SSH:** Android uyumlu SSH istemcisi; private key/known-host verileri Android Keystore korumasıyla saklanır. İlk bağlantıda fingerprint gösterilir; değişmiş host key sessizce kabul edilmez.
- **ZeroClaw:** Gateway REST + WebSocket. API şeması mümkünse kurulu gateway'in /api/openapi.json çıktısından keşfedilir; sürüm farklılıkları adaptör katmanında ele alınır.
- **GitHub:** Kullanıcının mevcut GitHub App'i. App JWT ve installation access token yalnızca sunucu tarafında üretilir; mobil istemci GitHub App private key'ini hiçbir zaman görmez.
- **Build:** GitHub Actions hosted runner. Azure VM'ye Android SDK/NDK kurmak veya VM diskini build için kullanmak yok.

## Mimari

    Android app (Compose)
       |
       +-- ZeroClaw Gateway: HTTPS/WSS + bearer pairing token
       |      Cloudflare Tunnel (önerilen) OR SSH local port-forward
       |
       +-- Mobile Control API (GitHub App broker + device pairing)
              |
              +-- GitHub App private key (VM'de, dosya izni 0600 veya secret store)
              +-- GitHub Installation API / Contents / Actions / Pull Requests
              +-- dar kapsamlı, denetlenebilir operasyonlar

**ZeroClaw Gateway** mevcut servistir; uygulama onu yeniden kurmaya veya konfigürasyonunu değiştirmeye çalışmadan önce keşfeder. **Mobile Control API** yalnızca GitHub App yetkilendirmesi ve mobil cihaz eşleştirmesi için gereken küçük servis sınırıdır. VM'de mümkünse loopback üzerinde çalışır; dış erişim Cloudflare Tunnel veya SSH port-forward ile sağlanır.

### Bağlantı yöntemleri

**A. Cloudflare Tunnel (varsayılan öneri)**
- Uygulama HTTPS/WSS üzerinden mevcut ZeroClaw gateway ve Mobile Control API'ye bağlanır.
- Cloudflare Access varsa resmi browser tabanlı login akışı kullanılır; Access secret/token APK içine gömülmez.
- Gateway'in loopback bind ve pairing authentication korumaları korunur.

**B. Doğrudan SSH**
- Uygulama SSH ile VM'ye bağlanır ve yalnızca loopback gateway/control API portlarına local forward açar.
- ZeroClaw portu public interface'e bind edilmez; güvenlik duvarında yeni public port açılması varsayılan değildir.
- Host-key fingerprint ilk bağlantıda kullanıcıya gösterilir ve sonraki bağlantılarda pinlenir.

Her iki yöntemde de ZeroClaw API bearer token'ı TLS/WSS veya SSH tüneli üzerinden taşınır. Token URL query string'ine, loglara veya crash raporlarına yazılmaz.

## GitHub App nasıl kullanılacak?

Mevcut GitHub App yeni uygulamanın GitHub kimliğidir; Android'e App private key koymak için kullanılmayacak.

1. GitHub App'in bu projede kullanılacak depolara kurulu (installed) olduğundan emin ol.
2. VM'deki Mobile Control API, App ID + private key ile kısa ömürlü App JWT üretir; kurulum için installation ID'yi bulur ve repository-scoped installation access token alır.
3. Token'lar mümkün olduğunca sadece backend belleğinde tutulur; Android'e installation token veya private key gönderilmez.
4. Backend, mobil uygulamaya GitHub işlemlerini dar kapsamlı kendi API'si üzerinden sunar. Repo allowlist, audit log ve kullanıcı onayı zorunludur.
5. App private key VM'de secret dosyası/secret store içinde tutulur; dosya sahibi servis kullanıcısı olur, izin 0600 olur. Git'e, APK'ya, build loguna veya destek çıktısına hiçbir zaman girmez.

**Başlangıç için önerilen GitHub App repository permissions:**

| İzin | Başlangıç seviyesi | Neden |
|---|---|---|
| Metadata | Read (zorunlu) | Kurulu depoları tanıma |
| Contents | Read & write | Dosya okuma, branch/commit ve release içeriği |
| Actions | Read | Workflow, job ve log görüntüleme |
| Pull requests | Read & write | PR inceleme/açma/güncelleme |
| Checks | Read | Check sonuçlarını gösterme |

Actions rerun gibi bir eylem gerçekten gerekirse Actions: write ayrıca açılır. Gereksiz izinler eklenmez. Mevcut App'in gerçek izinleri ve kurulu repo kapsamı kurulum sırasında doğrulanır; eksikse kullanıcıya gereken izin açıkça söylenir.

## İlk açılış akışı

1. Kullanıcı bağlantı yöntemini seçer: Cloudflare Tunnel veya SSH.
2. Sunucu adresi ve kimlik bilgileri girilir; SSH host key fingerprint doğrulanır.
3. Sistem salt-okunur ön kontrol yapar: OS/architecture, ZeroClaw binary/service, sürüm, gateway bind adresi, port ve mevcut servis dosyaları.
4. ZeroClaw bulunursa mevcut kuruluma dokunmadan pairing code üretir ve mobil cihazı eşleştirir.
5. Bulunmazsa kurulum planını gösterir. Dosya/servis değişiklikleri, yedekleme ve rollback adımları kullanıcı onayı olmadan uygulanmaz.
6. GitHub App broker mevcut mu kontrol edilir; değilse kurulum planı ve secret yerleşimi gösterilir.
7. İlk başarılı test: agent'a mesaj gönder, canlı yanıtı gör, Stop ile iptal et ve aynı oturumun geçmişini yeniden aç.

## Önerilen ekran haritası

| Ekran | Tek görevi |
|---|---|
| Welcome / Connect | Sunucu profili eklemek ve bağlantı yöntemini seçmek |
| Setup & Pairing | SSH/Tunnel testi, ZeroClaw keşfi ve güvenli eşleştirme |
| Agent Chat | Mesaj, streaming cevap, ekler ve Stop |
| Sessions | Önceki konuşmaları listelemek ve oturum değiştirmek |
| Activity & Approvals | Canlı tool olaylarını ve bekleyen onayları izlemek |
| GitHub | Kurulu depolar, branch, diff ve PR işlemleri |
| Actions & Releases | Workflow, log, artifact ve release takibi |
| Settings | Bağlantılar, agent alias, cihaz token'ı ve güvenlik |

Alt gezinme sade tutulur: **Chat · Tasks · GitHub · Settings**. Canlı olaylar ayrı, büyük bir dashboard kartı olmak yerine sohbet akışına gömülür.

## Veri ve güvenlik sınırları

- Android'de: server profile, pinned host fingerprint, pairing token ve UI tercihleri. Hassas veriler Android Keystore tabanlı şifreleme ile korunur.
- VM/backend'de: GitHub App private key, installation metadata, device pairing registry ve denetim kayıtları.
- ZeroClaw kendi oturum geçmişini ve agent state'ini kendi persistence mekanizmasında tutar; mobil uygulama ikinci bir doğruluk kaynağı yaratmaz.
- Sunucuya ilk kurulumdan önce servis/config dosyaları keşfedilir ve backup alınır.
- Agent komutları ve GitHub yazma eylemleri denetlenebilir; hassas eylemler için kullanıcı onayı gereklidir.
- Token, private key, password, pairing code ve Authorization header loglanmaz.
- Bir cihazın eşleştirmesi ayrı ayrı iptal edilebilir.

## Repo başlangıç yapısı

    app/                         # Android application
    core/model/                  # UI'dan bağımsız veri modelleri
    core/network/                # HTTP, WebSocket, retry ve API client
    core/security/               # Keystore, token ve SSH host-key storage
    core/ssh/                    # SSH connection + port forwarding
    feature/connect/              # Onboarding ve connection profiles
    feature/chat/                 # Agent chat ve session history
    feature/activity/             # Tool events, approvals, Stop
    feature/github/               # Repositories, diffs, PRs, Actions
    backend/mobile-control-api/  # GitHub App broker ve device pairing
    deploy/                       # Idempotent install, systemd, tunnel örnekleri
    docs/                         # Mimari, güvenlik ve geliştirme belgeleri
    .github/workflows/            # Android CI ve release

Bu klasörler uygulama kodu geldikçe oluşturulur; ilk dokümantasyon commit'i boş/işlevsiz placeholder dosyalar üretmez.

## Geliştirme belgeleri

- [Teknik mimari ve güvenlik kararları](docs/ARCHITECTURE.md)
- [Mevcut GitHub App kurulum rehberi](docs/GITHUB_APP_SETUP.md)
- [ZeroClaw'a verilecek uygulama geliştirme promptu](docs/ZEROCLAW_IMPLEMENTATION_PROMPT.md)
- [Kodlama ajanları için repo kuralları](AGENTS.md)

## Yol haritası

### Phase 0 — Repo ve sözleşmeler
- README, mimari, güvenlik sınırları ve uygulama promptu.
- ZeroClaw gateway sürüm/endpoint uyumluluk kontrol listesi.
- GitHub App izin matrisi ve secret yönetim standardı.

### Phase 1 — Android temel uygulama
- Kotlin/Compose proje iskeleti, navigation, tema, dependency/catalog ve CI.
- Bağlantı profili modeli; Keystore; SSH host-key onayı.
- Cloudflare URL ve SSH local-forward connection adapter interface'leri.

### Phase 2 — ZeroClaw bağlantısı
- Pairing code akışı ve token saklama.
- Gateway API discovery, WebSocket chat, streaming, reconnect ve session history.
- Tool event, approval request ve gerçek abort.

### Phase 3 — GitHub App broker
- VM için küçük, kısıtlı Mobile Control API.
- GitHub App JWT/installation-token üretimi, repo allowlist ve token rotation.
- Repo read, diff, Actions logs ve PR; yazma işlemlerine approval gate.

### Phase 4 — Güvenli kurulum sihirbazı
- Salt-okunur preflight, mevcut servisleri keşfetme ve versiyon tespiti.
- Yedekleme, dry-run plan, açık onay, idempotent kurulum ve rollback.
- Mevcut ZeroClaw/Cloudflare servislerini bozmadan entegrasyon.

### Phase 5 — Yayına hazırlık
- Unit/integration tests, GitHub Actions build, APK signing, release.
- Fiziksel Android cihazda Cloudflare, SSH, pairing, chat, reconnect, Stop ve GitHub testleri.

## İlk sürüm kabul kriterleri

- [ ] Android APK temiz bir CI runner'ında derlenir.
- [ ] Cloudflare Tunnel üzerinden HTTPS/WSS bağlantısı kurulur.
- [ ] SSH üzerinden host-key doğrulaması ve local port-forward çalışır.
- [ ] Mevcut ZeroClaw servisi keşfedilir; yeniden kurulum yapılmadan pair edilir.
- [ ] Farklı oturumların geçmişi ve canlı WebSocket olayları birbirine karışmaz.
- [ ] Stop gerçek gateway abort endpoint'ini çağırır ve sonucu UI'da doğrular.
- [ ] GitHub App private key APK'da veya Git repository'de bulunmaz.
- [ ] App sadece kurulu ve izin verilmiş depoları görür.
- [ ] Workflow logları okunur; commit/push/release işlemleri kullanıcı onayı olmadan yapılmaz.
- [ ] Setup başarısız olursa mevcut servis/config değişmeden kalır veya rollback çalışır.
- [ ] Fiziksel Android testleri tamamlanmadan release 'production-ready' olarak işaretlenmez.

## Kaynaklar ve başlangıç referansları

- ZeroClaw upstream: https://github.com/zeroclaw-labs/zeroclaw
- ZeroClaw REST API reference: https://github.com/zeroclaw-labs/zeroclaw/blob/master/.claude/skills/zeroclaw/references/rest-api.md
- ZeroClaw WebSocket client protocol: https://github.com/zeroclaw-labs/zeroclaw/blob/master/web/src/lib/ws.ts
- DYSSH'deki mevcut Android gateway adaptörü: https://github.com/dincer552/dyssh/blob/main/src/main/java/com/dincer552/dyssh/ZeroClawGatewayClient.kt
- DYSSH'deki mevcut task/session akışı: https://github.com/dincer552/dyssh/blob/main/src/main/java/com/dincer552/dyssh/AiAgentController.kt
- GitHub Apps: https://docs.github.com/en/apps

## Lisans

Lisans seçimi henüz yapılmadı. Bir lisans eklenmeden önce proje sahibi tarafından doğrulanacak.