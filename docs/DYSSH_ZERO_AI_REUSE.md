# DYSSH Zero AI ve WebSocket Yeniden Kullanım İncelemesi

## Referans bulguları
DYSSH README'si şu mevcut davranışları doğruluyor:
- Android paket: `com.dincer552.dyssh`
- SSH profil/credential/private-key/known-host saklama Android Keystore AES-GCM ile yapılıyor.
- İlk SSH host-key doğrulaması ve strict known-host checking var.
- Android AI runtime, ZeroClaw `ops` agent'ına Gateway WebSocket üzerinden bağlanıyor.
- Dokümante edilen mevcut adres: `https://zeroclaw.dinceryuksek.com/ws/chat`.
- Pairing mevcut authenticated SSH bağlantısı üzerinden başlatılıyor; dönen Gateway token Android Keystore şifreli saklanıyor.
- Chat history, streaming, abort ve delete Gateway HTTP/WebSocket API üzerinden işliyor.
- Gateway VM tarafında `127.0.0.1:42617` üzerinde dinliyor; Cloudflare Tunnel mevcut dağıtımda dış erişim sağlıyor.
- `dyssh-ai-agent.service` legacy ayrı bir worker olarak belirtilmiş; native WS geçişinde bridge/A2A parçaları kaldırılmış.

Bu README bulguları kod incelemesinin yerine geçmez. Aşama 0 sırasında gerçek Kotlin kaynakları bulunup akışlar doğrulanmalıdır.

## Uygulama stratejisi
- Zero AI ekranının UI düzeni, mesaj modeli ve canlı durum davranışları referans alınır.
- SSH, güvenlik ve ZeroClaw protokolü ayrı core modüllerine ayrılır.
- Uygulamanın yeni package/application identity'si korunur.
- Sabit Cloudflare URL bağımlılığı kaldırılır: yeni uygulamada SSH port-forward ile `127.0.0.1:42617` hedeflenir.
- Mevcut Cloudflare desteği ileride opsiyonel transport olabilir; varsayılan olmaz.
- WS protokolü ZeroClaw sürümüne göre adapter ile uygulanır; mesaj tipleri test fixture'larıyla sabitlenir.
- Chat session ID, agent seçimi, reconnect ve abort yaşam döngüsü açıkça yönetilir.

## İncelenecek kaynak alanları
1. Zero AI Compose screen ve UI state.
2. Chat ViewModel ve session selection.
3. Gateway REST/WebSocket repository/client.
4. Pairing başlatma komutu ve token lifecycle.
5. SSH port-forward ve reconnect.
6. Keystore wrapper ve credential models.
7. Tests/mock server/protocol fixtures.

## Taşıma ilkeleri
- Kod taşımadan önce DYSSH lisansı ve dosya bağımlılıkları kontrol edilir.
- DYSSH signing config, package id, updater, store integration ve ürün dışı ekranlar taşınmaz.
- Gereken modül bağımsızlaştırılır; aksi durumda yeni app'e uygun temiz implementasyon yapılır.
- Kaynak notları dosya yolu ve sınıf isimleriyle tutulur.
- Eski app'teki davranışı görmeden sahte/uydurma protokol oluşturulmaz.
