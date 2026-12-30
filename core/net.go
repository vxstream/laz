package main

import (
	"context"
	"encoding/json"
	"errors"
	"io"
	"net"
	"net/http"
	"net/url"
	"os"
	"path/filepath"
	"strings"
	"sync"
	"sync/atomic"
	"time"

	"github.com/xtls/xray-core/core"
)

// ─── Прокси-пинг ─────────────────────────────────────────────────────────
//
// Это НЕ tcping. Для каждого сервера поднимается микро-инстанс Xray, и через сам
// прокси (VLESS/Reality/Hysteria2/…) уходит настоящий HTTP-запрос:
//   full — время первого ответа вместе со всеми рукопожатиями;
//   rtt  — лучший из повторных запросов по уже открытому каналу, т.е. чистая
//          задержка «телефон → сервер → интернет → обратно».

type pingItem struct {
	ID         string            `json:"id"`
	Config     json.RawMessage   `json:"config"`
	Tag        string            `json:"tag"`
	URL        string            `json:"url"`
	Candidates []json.RawMessage `json:"candidates"`
}
type pingReq struct {
	Items       []pingItem `json:"items"`
	URL         string     `json:"url"`
	Fallback    string     `json:"fallback"`
	Fallbacks   []string   `json:"fallbacks"`
	Timeout     int        `json:"timeout"`
	Concurrency int        `json:"concurrency"`
	Rounds      int        `json:"rounds"`
	Retries     int        `json:"retries"`
	Geo         bool       `json:"geo"`
	SpeedSec    int        `json:"speedSec"`
	SpeedURL    string     `json:"speedUrl"`
}
type event struct {
	ID   string  `json:"id"`
	T    string  `json:"t"` // start | ok | retry | fail | geo | speed | speedEnd
	Rtt  int     `json:"rtt,omitempty"`
	Full int     `json:"full,omitempty"`
	Err  string  `json:"err,omitempty"`
	Loc  string  `json:"loc,omitempty"`
	IP   string  `json:"ip,omitempty"`
	Mbps float64 `json:"mbps,omitempty"`
}
type pingJob struct {
	ev           chan event
	cancel       context.CancelFunc
	candidateSem chan struct{}
}

var (
	jobs  sync.Map
	jobID atomic.Int64
)

type task struct {
	it      pingItem
	attempt int
}

func pingOpen(raw []byte) (int64, error) {
	var r pingReq
	if err := json.Unmarshal(raw, &r); err != nil {
		return 0, err
	}
	if r.Concurrency <= 0 {
		r.Concurrency = 32
	}
	if r.Timeout <= 0 {
		r.Timeout = 4000
	}
	if r.Rounds <= 0 {
		r.Rounds = 2
	}
	ctx, cancel := context.WithCancel(context.Background())
	j := &pingJob{ev: make(chan event, len(r.Items)*4+64), cancel: cancel, candidateSem: make(chan struct{}, min(r.Concurrency, 64))}
	id := jobID.Add(1)
	jobs.Store(id, j)
	go j.run(ctx, &r)
	return id, nil
}

func (j *pingJob) send(ctx context.Context, e event) {
	select {
	case j.ev <- e:
	case <-ctx.Done():
	}
}

func (j *pingJob) run(ctx context.Context, r *pingReq) {
	queue := make(chan task, len(r.Items)*(r.Retries+1)+1)
	var left, geo sync.WaitGroup
	left.Add(len(r.Items))
	for _, it := range r.Items {
		queue <- task{it, 0}
	}
	n := min(r.Concurrency, max(len(r.Items), 1))
	for range n {
		go func() {
			for t := range queue {
				if ctx.Err() != nil {
					left.Done()
					continue
				}
				if j.probe(ctx, r, t, &geo) || t.attempt >= r.Retries {
					left.Done()
				} else {
					queue <- task{t.it, t.attempt + 1}
				}
			}
		}()
	}
	left.Wait()
	close(queue)
	geo.Wait()
	close(j.ev)
}

func newClient(i *core.Instance, tag string) *http.Client {
	return &http.Client{
		Transport: &http.Transport{
			DialContext:         dialer(i, tag),
			MaxIdleConnsPerHost: 2,
			TLSHandshakeTimeout: 8 * time.Second,
			DisableCompression:  true,
		},
		CheckRedirect: func(*http.Request, []*http.Request) error { return http.ErrUseLastResponse },
	}
}

func hit(ctx context.Context, c *http.Client, u string) (time.Duration, int, error) {
	rq, err := http.NewRequestWithContext(ctx, http.MethodGet, u, nil)
	if err != nil {
		return 0, 0, err
	}
	rq.Header.Set("User-Agent", "Mozilla/5.0")
	t := time.Now()
	rs, err := c.Do(rq)
	if err != nil {
		var ue *url.Error
		if errors.As(err, &ue) {
			err = ue.Err
		}
		return 0, 0, err
	}
	d := time.Since(t)
	io.Copy(io.Discard, io.LimitReader(rs.Body, 1<<16))
	rs.Body.Close()
	if rs.StatusCode >= 400 {
		return d, rs.StatusCode, errors.New("HTTP " + rs.Status)
	}
	return d, rs.StatusCode, nil
}

func (j *pingJob) probe(ctx context.Context, r *pingReq, t task, geo *sync.WaitGroup) bool {
	it := t.it
	last := t.attempt >= r.Retries
	fail := func(err error) bool {
		k := "retry"
		if last {
			k = "fail"
		}
		j.send(ctx, event{ID: it.ID, T: k, Err: shortErr(err)})
		return false
	}
	if t.attempt == 0 {
		j.send(ctx, event{ID: it.ID, T: "start"})
	}
	u := it.URL
	if u == "" {
		u = r.URL
	}
	if t.attempt > 0 {
		if len(r.Fallbacks) > 0 {
			u = r.Fallbacks[(t.attempt-1)%len(r.Fallbacks)]
		} else if r.Fallback != "" {
			u = r.Fallback
		}
	}

	configs := append([]json.RawMessage{it.Config}, it.Candidates...)
	deadline := time.Now().Add(time.Duration(r.Timeout) * time.Millisecond)
	searchCtx, cancelSearch := context.WithDeadline(ctx, deadline)
	type candidateResult struct {
		i       *core.Instance
		c       *http.Client
		full    time.Duration
		err     error
		valid   bool
		release func()
	}
	results := make(chan candidateResult, len(configs))
	jobs := make(chan json.RawMessage, len(configs))
	for _, cfg := range configs {
		jobs <- cfg
	}
	close(jobs)
	var workers sync.WaitGroup
	for range min(len(configs), 4) {
		workers.Add(1)
		go func() {
			defer workers.Done()
			for cfg := range jobs {
				select {
				case j.candidateSem <- struct{}{}:
				case <-searchCtx.Done():
					return
				}
				release := func() { <-j.candidateSem }
				if searchCtx.Err() != nil {
					release()
					return
				}
				i, e := newInstance(cfg)
				if e != nil {
					release()
					results <- candidateResult{err: e}
					continue
				}
				c := newClient(i, it.Tag)
				full, _, e := hit(searchCtx, c, u)
				if e != nil {
					c.CloseIdleConnections()
					i.Close()
					release()
					results <- candidateResult{err: e, valid: true}
					continue
				}
				results <- candidateResult{i: i, c: c, full: full, valid: true, release: release}
			}
		}()
	}
	go func() {
		workers.Wait()
		close(results)
	}()
	var winner *candidateResult
	var lastErr error
	valid := 0
	for result := range results {
		if result.valid {
			valid++
		}
		if result.err != nil {
			lastErr = result.err
			continue
		}
		if winner == nil {
			winner = &result
			cancelSearch()
		} else {
			result.c.CloseIdleConnections()
			result.i.Close()
			result.release()
		}
	}
	cancelSearch()
	if winner == nil {
		if valid == 0 {
			if lastErr == nil {
				lastErr = ctx.Err()
			}
			if lastErr == nil {
				lastErr = errors.New("invalid ping config")
			}
			j.send(ctx, event{ID: it.ID, T: "fail", Err: shortErr(lastErr)})
			return true
		}
		if lastErr == nil {
			lastErr = errors.New("no outbound responded")
		}
		return fail(lastErr)
	}

	i, c, full := winner.i, winner.c, winner.full
	done := func() { c.CloseIdleConnections(); i.Close(); winner.release() }
	tctx, cancel := context.WithDeadline(ctx, deadline)
	best := time.Duration(0)
	for k := 0; k < r.Rounds; k++ {
		d, _, e := hit(tctx, c, u)
		if e != nil {
			break
		}
		if best == 0 || d < best {
			best = d
		}
	}
	cancel()
	if best == 0 || best > full {
		best = full
	}
	ms := func(d time.Duration) int { return max(1, int(d.Milliseconds())) }
	j.send(ctx, event{ID: it.ID, T: "ok", Rtt: ms(best), Full: ms(full)})

	if !r.Geo && r.SpeedSec <= 0 {
		go done()
		return true
	}
	geo.Add(1)
	go func() {
		defer geo.Done()
		defer done()
		if r.Geo {
			gctx, gc := context.WithTimeout(ctx, 6*time.Second)
			ip, loc := whoami(gctx, c, u)
			gc()
			if loc != "" {
				j.send(ctx, event{ID: it.ID, T: "geo", Loc: loc, IP: ip})
			}
		}
		if r.SpeedSec > 0 {
			j.speed(ctx, c, it.ID, r)
		}
	}()
	return true
}

func (j *pingJob) speed(ctx context.Context, c *http.Client, id string, r *pingReq) {
	sctx, cancel := context.WithTimeout(ctx, time.Duration(r.SpeedSec)*time.Second)
	defer cancel()
	var total atomic.Int64
	start := time.Now()
	for range 3 {
		go func() {
			for sctx.Err() == nil {
				rq, _ := http.NewRequestWithContext(sctx, "GET", r.SpeedURL, nil)
				rs, err := c.Do(rq)
				if err != nil {
					return
				}
				b := make([]byte, 32<<10)
				for {
					n, e := rs.Body.Read(b)
					total.Add(int64(n))
					if e != nil {
						break
					}
				}
				rs.Body.Close()
			}
		}()
	}
	tk := time.NewTicker(250 * time.Millisecond)
	defer tk.Stop()
	prev, prevT, best := int64(0), start, 0.0
	for {
		select {
		case <-tk.C:
			now, t := total.Load(), time.Now()
			m := float64(now-prev) * 8 / 1e6 / t.Sub(prevT).Seconds()
			prev, prevT = now, t
			best = max(best, m)
			j.send(ctx, event{ID: id, T: "speed", Mbps: m})
		case <-sctx.Done():
			avg := float64(total.Load()) * 8 / 1e6 / time.Since(start).Seconds()
			j.send(ctx, event{ID: id, T: "speedEnd", Mbps: max(avg, best*0.8)})
			return
		}
	}
}

// pingNext ждёт следующее событие (пачкой). nil — задание закончено.
func pingNext(id int64, wait time.Duration) []byte {
	v, ok := jobs.Load(id)
	if !ok {
		return nil
	}
	j := v.(*pingJob)
	out := []event{}
	select {
	case e, ok := <-j.ev:
		if !ok {
			jobs.Delete(id)
			j.cancel()
			return nil
		}
		out = append(out, e)
	case <-time.After(wait):
		return []byte("[]")
	}
	for len(out) < 64 {
		select {
		case e, ok := <-j.ev:
			if !ok {
				b, _ := json.Marshal(out)
				return b
			}
			out = append(out, e)
			continue
		default:
		}
		break
	}
	b, _ := json.Marshal(out)
	return b
}

func pingClose(id int64) {
	if v, ok := jobs.LoadAndDelete(id); ok {
		v.(*pingJob).cancel()
	}
}

// ─── «Где я?» ────────────────────────────────────────────────────────────

func getText(ctx context.Context, c *http.Client, u string) string {
	rq, err := http.NewRequestWithContext(ctx, "GET", u, nil)
	if err != nil {
		return ""
	}
	rq.Header.Set("User-Agent", "Mozilla/5.0")
	rs, err := c.Do(rq)
	if err != nil {
		return ""
	}
	defer rs.Body.Close()
	b, _ := io.ReadAll(io.LimitReader(rs.Body, 1<<16))
	if rs.StatusCode != 200 {
		return ""
	}
	return string(b)
}

func whoami(ctx context.Context, c *http.Client, near string) (ip, loc string) {
	// если пинговали через Cloudflare — переиспользуем то же соединение
	first := "http://cp.cloudflare.com/cdn-cgi/trace"
	if u, err := url.Parse(near); err == nil && strings.HasSuffix(u.Hostname(), "cloudflare.com") {
		first = u.Scheme + "://" + u.Host + "/cdn-cgi/trace"
	}
	for _, u := range []string{first, "https://www.cloudflare.com/cdn-cgi/trace"} {
		for _, l := range strings.Split(getText(ctx, c, u), "\n") {
			if v, ok := strings.CutPrefix(l, "ip="); ok {
				ip = strings.TrimSpace(v)
			}
			if v, ok := strings.CutPrefix(l, "loc="); ok {
				loc = strings.TrimSpace(v)
			}
		}
		if len(loc) == 2 && loc != "XX" {
			return
		}
	}
	var a struct{ IP, Country string }
	if json.Unmarshal([]byte(getText(ctx, c, "https://api.country.is/")), &a) == nil && a.Country != "" {
		return a.IP, a.Country
	}
	var b struct {
		IP string `json:"ip"`
		CC string `json:"country_code"`
	}
	if json.Unmarshal([]byte(getText(ctx, c, "https://ipwho.is/?fields=ip,country_code")), &b) == nil {
		return b.IP, b.CC
	}
	return ip, ""
}

// ─── HTTP: подписки, geo-базы, проверка канала ───────────────────────────

type fetchReq struct {
	Op      string            `json:"op"` // get | whoami | probe | file
	URL     string            `json:"url"`
	Headers map[string]string `json:"headers"`
	Timeout int               `json:"timeout"`
	Via     string            `json:"via"` // direct | core | config
	Tag     string            `json:"tag"`
	Config  json.RawMessage   `json:"config"`
	File    string            `json:"file"`
}
type fetchRes struct {
	OK      bool              `json:"ok"`
	Status  int               `json:"status,omitempty"`
	Headers map[string]string `json:"headers,omitempty"`
	Body    string            `json:"body,omitempty"`
	Err     string            `json:"err,omitempty"`
	URL     string            `json:"url,omitempty"`
	IP      string            `json:"ip,omitempty"`
	Loc     string            `json:"loc,omitempty"`
	Ms      int               `json:"ms,omitempty"`
}

func fetch(raw []byte) (res fetchRes) {
	var r fetchReq
	if err := json.Unmarshal(raw, &r); err != nil {
		res.Err = err.Error()
		return
	}
	if r.Timeout <= 0 {
		r.Timeout = 12000
	}
	ctx, cancel := context.WithTimeout(context.Background(), time.Duration(r.Timeout)*time.Millisecond)
	defer cancel()

	var c *http.Client
	switch r.Via {
	case "core":
		i := current()
		if i == nil {
			res.Err = "core is not running"
			return
		}
		c = newClient(i, r.Tag)
	case "config":
		i, err := newInstance(r.Config)
		if err != nil {
			res.Err = shortErr(err)
			return
		}
		defer i.Close()
		c = newClient(i, r.Tag)
	default:
		d := &net.Dialer{Timeout: 8 * time.Second}
		c = &http.Client{Transport: &http.Transport{DialContext: d.DialContext, ForceAttemptHTTP2: true, TLSHandshakeTimeout: 8 * time.Second}}
	}
	defer c.CloseIdleConnections()

	switch r.Op {
	case "whoami":
		res.IP, res.Loc = whoami(ctx, c, "")
		res.OK = res.Loc != ""
		return
	case "probe":
		d, st, err := hit(ctx, c, r.URL)
		res.Status, res.Ms, res.OK, res.Err = st, int(d.Milliseconds()), err == nil, shortErr(err)
		return
	}

	// подписка: обычный GET с редиректами
	c.CheckRedirect = func(q *http.Request, via []*http.Request) error {
		if len(via) > 6 {
			return errors.New("too many redirects")
		}
		for k, v := range r.Headers {
			q.Header.Set(k, v)
		}
		return nil
	}
	rq, err := http.NewRequestWithContext(ctx, "GET", r.URL, nil)
	if err != nil {
		res.Err = err.Error()
		return
	}
	for k, v := range r.Headers {
		rq.Header.Set(k, v)
	}
	rs, err := c.Do(rq)
	if err != nil {
		var ue *url.Error
		if errors.As(err, &ue) {
			err = ue.Err
		}
		res.Err = shortErr(err)
		return
	}
	defer rs.Body.Close()
	res.Status, res.URL = rs.StatusCode, rs.Request.URL.String()
	res.Headers = map[string]string{}
	for k, v := range rs.Header {
		if len(v) > 0 {
			res.Headers[strings.ToLower(k)] = v[0]
		}
	}
	if r.Op == "file" {
		if rs.StatusCode != 200 {
			res.Err = "HTTP " + rs.Status
			return
		}
		tmp := r.File + ".tmp"
		f, err := os.Create(tmp)
		if err != nil {
			res.Err = err.Error()
			return
		}
		_, err = io.Copy(f, rs.Body)
		f.Close()
		if err != nil {
			os.Remove(tmp)
			res.Err = shortErr(err)
			return
		}
		os.MkdirAll(filepath.Dir(r.File), 0o755)
		if err = os.Rename(tmp, r.File); err != nil {
			res.Err = err.Error()
			return
		}
		res.OK = true
		return
	}
	b, err := io.ReadAll(io.LimitReader(rs.Body, 24<<20))
	if err != nil {
		res.Err = shortErr(err)
		return
	}
	res.Body = strings.ToValidUTF8(string(b), "")
	res.OK = rs.StatusCode >= 200 && rs.StatusCode < 300
	if !res.OK {
		res.Err = "HTTP " + rs.Status
	}
	return
}
