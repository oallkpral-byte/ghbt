// Пакет wabridge — мост между Android-приложением и WhatsApp (библиотека whatsmeow).
// Приложение работает как «связанное устройство» (как WhatsApp Web).
package wabridge

import (
	"context"
	"database/sql"
	"fmt"
	"os"
	"path/filepath"
	"strings"
	"sync"

	"go.mau.fi/whatsmeow"
	"go.mau.fi/whatsmeow/proto/waE2E"
	"go.mau.fi/whatsmeow/store/sqlstore"
	"go.mau.fi/whatsmeow/types"
	"go.mau.fi/whatsmeow/types/events"
	waLog "go.mau.fi/whatsmeow/util/log"
	"google.golang.org/protobuf/proto"
	"modernc.org/sqlite"
)

func init() { sql.Register("sqlite3", &sqlite.Driver{}) }

// Listener реализуется на стороне Kotlin.
// kind: 0 — текст/прочее, 1 — голосовое (media = путь к .ogg), 2 — звонок.
type Listener interface {
	OnConnected()
	OnLoggedOut()
	OnMessage(id string, jid string, chatName string, sender string, text string, media string, kind int64, ts int64, out bool)
}

var (
	mu       sync.Mutex
	client   *whatsmeow.Client
	listener Listener
	dataDir  string
	groups   = map[string]string{}
)

func Start(dir string, l Listener) error {
	mu.Lock()
	defer mu.Unlock()
	if client != nil {
		return nil
	}
	dataDir, listener = dir, l
	_ = os.MkdirAll(filepath.Join(dir, "voice"), 0o755)
	ctx := context.Background()
	dsn := "file:" + filepath.Join(dir, "wa.db") + "?_pragma=foreign_keys(1)&_pragma=busy_timeout(10000)"
	container, err := sqlstore.New(ctx, "sqlite3", dsn, waLog.Noop)
	if err != nil {
		return err
	}
	dev, err := container.GetFirstDevice(ctx)
	if err != nil {
		return err
	}
	c := whatsmeow.NewClient(dev, waLog.Noop)
	c.AddEventHandler(handle)
	client = c
	if c.Store.ID != nil {
		return c.Connect()
	}
	return nil
}

func IsPaired() bool {
	mu.Lock()
	defer mu.Unlock()
	return client != nil && client.Store.ID != nil
}

// PairWithPhone возвращает 8-значный код, его нужно ввести в WhatsApp:
// Настройки → Связанные устройства → Привязать устройство → По номеру телефона.
func PairWithPhone(phone string) (string, error) {
	mu.Lock()
	c := client
	mu.Unlock()
	if c == nil {
		return "", fmt.Errorf("мост не запущен")
	}
	var b strings.Builder
	for _, r := range phone {
		if r >= '0' && r <= '9' {
			b.WriteRune(r)
		}
	}
	if !c.IsConnected() {
		if err := c.Connect(); err != nil {
			return "", err
		}
	}
	return c.PairPhone(context.Background(), b.String(), true, whatsmeow.PairClientChrome, "Chrome (Android)")
}

func SendText(jid string, text string) error {
	mu.Lock()
	c := client
	mu.Unlock()
	if c == nil {
		return fmt.Errorf("мост не запущен")
	}
	to, err := types.ParseJID(jid)
	if err != nil {
		return err
	}
	_, err = c.SendMessage(context.Background(), to, &waE2E.Message{Conversation: proto.String(text)})
	return err
}

func handle(evt interface{}) {
	switch v := evt.(type) {
	case *events.Connected, *events.PairSuccess:
		listener.OnConnected()
	case *events.LoggedOut:
		listener.OnLoggedOut()
	case *events.Message:
		onMessage(v)
	case *events.CallOffer:
		name := chatName(v.From, "", false)
		listener.OnMessage("call|"+v.CallID, v.From.String(), name, name, "📞 Входящий звонок WhatsApp", "", 2, v.Timestamp.Unix(), false)
	}
}

func onMessage(v *events.Message) {
	m := v.Message
	if m == nil {
		return
	}
	text := m.GetConversation()
	if text == "" && m.GetExtendedTextMessage() != nil {
		text = m.GetExtendedTextMessage().GetText()
	}
	var kind int64
	media := ""
	switch {
	case m.GetAudioMessage() != nil:
		a := m.GetAudioMessage()
		kind = 1
		text = fmt.Sprintf("🎤 Голосовое сообщение (%d с)", a.GetSeconds())
		if data, err := client.Download(context.Background(), a); err == nil {
			p := filepath.Join(dataDir, "voice", v.Info.ID+".ogg")
			if os.WriteFile(p, data, 0o644) == nil {
				media = p
			}
		}
	case m.GetImageMessage() != nil:
		text = "📷 Фото " + m.GetImageMessage().GetCaption()
	case m.GetVideoMessage() != nil:
		text = "🎥 Видео " + m.GetVideoMessage().GetCaption()
	case m.GetDocumentMessage() != nil:
		text = "📄 Документ " + m.GetDocumentMessage().GetFileName()
	case m.GetStickerMessage() != nil:
		text = "Стикер"
	}
	text = strings.TrimSpace(text)
	if text == "" {
		return
	}
	chat := v.Info.Chat
	listener.OnMessage(v.Info.ID, chat.String(), chatName(chat, v.Info.PushName, v.Info.IsFromMe),
		v.Info.PushName, text, media, kind, v.Info.Timestamp.Unix(), v.Info.IsFromMe)
}

func chatName(chat types.JID, push string, fromMe bool) string {
	ctx := context.Background()
	if chat.Server == types.GroupServer {
		mu.Lock()
		n, ok := groups[chat.String()]
		mu.Unlock()
		if ok {
			return n
		}
		if gi, err := client.GetGroupInfo(ctx, chat); err == nil && gi.Name != "" {
			mu.Lock()
			groups[chat.String()] = gi.Name
			mu.Unlock()
			return gi.Name
		}
		return chat.User
	}
	if ci, err := client.Store.Contacts.GetContact(ctx, chat); err == nil {
		if ci.FullName != "" {
			return ci.FullName
		}
		if ci.PushName != "" {
			return ci.PushName
		}
	}
	if !fromMe && push != "" {
		return push
	}
	return chat.User
}
