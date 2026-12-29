// Package main — «Лаз»-ядро: Xray-core (с нативным Hysteria 2) в виде одной .so с JNI.
package main

import (
	"bytes"
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"os"
	"runtime"
	"runtime/debug"
	"strconv"
	"strings"
	"sync"
	"time"

	xlog "github.com/xtls/xray-core/common/log"
	xnet "github.com/xtls/xray-core/common/net"
	"github.com/xtls/xray-core/common/serial"
	"github.com/xtls/xray-core/common/session"
	"github.com/xtls/xray-core/core"
	"github.com/xtls/xray-core/features/stats"
	xconf "github.com/xtls/xray-core/infra/conf"
	conf "github.com/xtls/xray-core/infra/conf/serial"
	_ "laz/core/distro"
	"net"
)

func main() {}

var (
	mu   sync.Mutex
	inst *core.Instance
	logs = &ring{level: xlog.Severity_Warning}
)

func initCore(assets string) {
	os.Setenv("xray.location.asset", assets)
	os.Setenv("XRAY_LOCATION_ASSET", assets)
	debug.SetGCPercent(60)
	debug.SetMemoryLimit(300 << 20)
	xlog.RegisterHandler(logs)
	xconf.AllowPlaintextOutbound = true
}

// build превращает JSON в core.Config. Лог-приложение Xray выкидываем: оно
// глобально перехватывает обработчик, а у нас одновременно живут десятки
// инстансов (пинг) и свой кольцевой буфер.
func build(cfg []byte) (*core.Config, error) {
	c, err := conf.DecodeJSONConfig(bytes.NewReader(cfg))
	if err != nil {
		return nil, err
	}
	pb, err := c.Build()
	if err != nil {
		return nil, err
	}
	apps := pb.App[:0]
	for _, a := range pb.App {
		if a.Type != "xray.app.log.Config" {
			apps = append(apps, a)
		}
	}
	pb.App = apps
	return pb, nil
}

func newInstance(cfg []byte) (i *core.Instance, err error) {
	defer func() {
		if r := recover(); r != nil {
			i, err = nil, fmt.Errorf("panic: %v", r)
		}
	}()
	pb, err := build(cfg)
	if err != nil {
		return nil, err
	}
	i, err = core.New(pb)
	if err != nil {
		return nil, err
	}
	if err = i.Start(); err != nil {
		i.Close()
		return nil, err
	}
	return i, nil
}

// startCore: сперва разбираем новый конфиг, и только потом гасим старый инстанс —
// при переключении сервера туннель простаивает миллисекунды.
func startCore(cfg []byte, tunFd int) error {
	mu.Lock()
	defer mu.Unlock()
	if tunFd >= 0 {
		os.Setenv("xray.tun.fd", strconv.Itoa(tunFd))
		os.Setenv("XRAY_TUN_FD", strconv.Itoa(tunFd))
	}
	pb, err := build(cfg)
	if err != nil {
		return err
	}
	if inst != nil {
		inst.Close()
		inst = nil
	}
	n, err := core.New(pb)
	if err != nil {
		return err
	}
	if err = n.Start(); err != nil {
		n.Close()
		return err
	}
	inst = n
	return nil
}

func stopCore() {
	mu.Lock()
	defer mu.Unlock()
	if inst != nil {
		inst.Close()
		inst = nil
	}
	go func() { runtime.GC(); debug.FreeOSMemory() }()
}

func current() *core.Instance {
	mu.Lock()
	defer mu.Unlock()
	return inst
}

// readStats: суммарные счётчики по outbound-тегам.
func readStats() map[string][2]int64 {
	res := map[string][2]int64{}
	i := current()
	if i == nil {
		return res
	}
	m, ok := i.GetFeature(stats.ManagerType()).(stats.Manager)
	if !ok {
		return res
	}
	vis, ok := m.(interface {
		VisitCounters(func(string, stats.Counter) bool)
	})
	if !ok {
		return res
	}
	vis.VisitCounters(func(name string, c stats.Counter) bool {
		p := strings.Split(name, ">>>")
		if len(p) == 4 && p[0] == "outbound" {
			v := res[p[1]]
			if p[3] == "uplink" {
				v[0] = c.Value()
			} else {
				v[1] = c.Value()
			}
			res[p[1]] = v
		}
		return true
	})
	return res
}

// dialer возвращает DialContext поверх инстанса Xray; tag != "" — принудительный outbound.
func dialer(i *core.Instance, tag string) func(context.Context, string, string) (net.Conn, error) {
	return func(ctx context.Context, network, addr string) (net.Conn, error) {
		dest, err := xnet.ParseDestination("tcp:" + addr)
		if err != nil {
			return nil, err
		}
		// контекст соединения не должен умирать вместе с запросом
		dctx := context.Background()
		if tag != "" {
			dctx = session.SetForcedOutboundTagToContext(dctx, tag)
		}
		return core.Dial(dctx, i, dest)
	}
}

func validate(cfg []byte) error {
	pb, err := build(cfg)
	if err != nil {
		return err
	}
	i, err := core.New(pb)
	if i != nil {
		i.Close()
	}
	return err
}

// ─── журнал ──────────────────────────────────────────────────────────────

type ring struct {
	sync.Mutex
	level xlog.Severity
	seq   int64
	buf   []logLine
}
type logLine struct {
	Seq int64  `json:"s"`
	At  int64  `json:"t"`
	Lvl string `json:"l"`
	Msg string `json:"m"`
}

func (r *ring) Severity() xlog.Severity { return r.level }
func (r *ring) Handle(m xlog.Message) {
	lvl, msg := "info", ""
	switch v := m.(type) {
	case *xlog.GeneralMessage:
		if v.Severity > r.level {
			return
		}
		lvl = strings.ToLower(v.Severity.String())
		msg = serial.ToString(v.Content)
	case *xlog.AccessMessage:
		if r.level < xlog.Severity_Info {
			return
		}
		lvl, msg = "access", v.String()
	default:
		if r.level < xlog.Severity_Info {
			return
		}
		msg = m.String()
	}
	if strings.Contains(msg, "is deprecated, not recommended") {
		return // советы авторам конфигов: пользователь тут ничего не решает
	}
	r.add(lvl, msg)
}
func (r *ring) add(lvl, msg string) {
	if len(msg) > 600 {
		msg = msg[:600] + "…"
	}
	r.Lock()
	r.seq++
	r.buf = append(r.buf, logLine{r.seq, time.Now().UnixMilli(), lvl, msg})
	if len(r.buf) > 600 {
		r.buf = append([]logLine(nil), r.buf[len(r.buf)-400:]...)
	}
	r.Unlock()
}
func (r *ring) since(seq int64) []byte {
	r.Lock()
	defer r.Unlock()
	out := []logLine{}
	for _, l := range r.buf {
		if l.Seq > seq {
			out = append(out, l)
		}
	}
	b, _ := json.Marshal(out)
	return b
}

func shortErr(err error) string {
	if err == nil {
		return ""
	}
	if errors.Is(err, context.DeadlineExceeded) || os.IsTimeout(err) {
		return "timeout"
	}
	s := err.Error()
	if k := strings.LastIndex(s, " > "); k >= 0 {
		s = s[k+3:]
	}
	return s
}

// geoCodes читает только коды категорий из .dat (верхний уровень protobuf), не разбирая мегабайты содержимого.
func geoCodes(path string) []byte {
	b, err := os.ReadFile(path)
	if err != nil {
		return nil
	}
	varint := func(p int) (uint64, int) {
		var v uint64
		for s := 0; p < len(b) && s < 64; s += 7 {
			c := b[p]
			p++
			v |= uint64(c&0x7f) << s
			if c < 0x80 {
				return v, p
			}
		}
		return 0, len(b)
	}
	var sb strings.Builder
	for p := 0; p < len(b); {
		_, p = varint(p) // тег entry
		n, q := varint(p)
		end := q + int(n)
		if q < len(b) && b[q] == 0x0a { // code = 1
			l, r := varint(q + 1)
			if r+int(l) <= len(b) {
				sb.WriteString(strings.ToLower(string(b[r : r+int(l)])))
				sb.WriteByte(' ')
			}
		}
		if end <= p {
			break
		}
		p = end
	}
	return []byte(sb.String())
}
