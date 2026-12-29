//go:build laztun

// Проверка туннеля без Android: вместо /dev/net/tun — сокет-пара, вместо телефона — стек gVisor.
// tools/test-tun.sh собирает и запускает. LAZ_CFG=run.json[,run2.json]
package main

import (
	"context"
	"encoding/binary"
	"fmt"
	"io"
	"net"
	"net/http"
	"os"
	"strings"
	"testing"
	"time"

	"golang.org/x/net/dns/dnsmessage"
	"golang.org/x/sys/unix"
	"gvisor.dev/gvisor/pkg/buffer"
	"gvisor.dev/gvisor/pkg/tcpip"
	"gvisor.dev/gvisor/pkg/tcpip/adapters/gonet"
	"gvisor.dev/gvisor/pkg/tcpip/header"
	"gvisor.dev/gvisor/pkg/tcpip/link/channel"
	"gvisor.dev/gvisor/pkg/tcpip/network/ipv4"
	"gvisor.dev/gvisor/pkg/tcpip/stack"
	"gvisor.dev/gvisor/pkg/tcpip/transport/tcp"
	"gvisor.dev/gvisor/pkg/tcpip/transport/udp"
)

func phone(t *testing.T, fd int) *stack.Stack {
	s := stack.New(stack.Options{NetworkProtocols: []stack.NetworkProtocolFactory{ipv4.NewProtocol}, TransportProtocols: []stack.TransportProtocolFactory{tcp.NewProtocol, udp.NewProtocol}})
	ep := channel.New(4096, 1500, "")
	if e := s.CreateNIC(1, ep); e != nil {
		t.Fatal(e)
	}
	s.AddProtocolAddress(1, tcpip.ProtocolAddress{Protocol: ipv4.ProtocolNumber, AddressWithPrefix: tcpip.AddrFrom4([4]byte{172, 19, 0, 1}).WithPrefix()}, stack.AddressProperties{})
	s.SetRouteTable([]tcpip.Route{{Destination: header.IPv4EmptySubnet, NIC: 1}})
	ra := tcpip.TCPReceiveBufferSizeRangeOption{Min: 4 << 10, Default: 1 << 20, Max: 8 << 20}
	s.SetTransportProtocolOption(tcp.ProtocolNumber, &ra)
	wait := func(ev int16) { unix.Poll([]unix.PollFd{{Fd: int32(fd), Events: ev}}, 100) }
	go func() {
		for {
			p := ep.ReadContext(context.Background())
			if p == nil {
				return
			}
			b := p.ToView().AsSlice()
			for {
				if _, err := unix.Write(fd, b); err != unix.EAGAIN {
					break
				}
				wait(unix.POLLOUT)
			}
			p.DecRef()
		}
	}()
	go func() {
		b := make([]byte, 65536)
		for {
			n, err := unix.Read(fd, b)
			if err == unix.EINTR || err == unix.EAGAIN {
				wait(unix.POLLIN)
				continue
			}
			if err != nil || n <= 0 {
				return
			}
			p := stack.NewPacketBuffer(stack.PacketBufferOptions{Payload: buffer.MakeWithData(append([]byte(nil), b[:n]...))})
			ep.InjectInbound(ipv4.ProtocolNumber, p)
			p.DecRef()
		}
	}()
	return s
}

func full(ip string, port int) tcpip.FullAddress {
	return tcpip.FullAddress{NIC: 1, Addr: tcpip.AddrFromSlice(net.ParseIP(ip).To4()), Port: uint16(port)}
}

func query(s *stack.Stack, name string, qt dnsmessage.Type) (ips []string, rc string, d time.Duration, err error) {
	a := full("172.19.0.2", 53)
	c, err := gonet.DialUDP(s, nil, &a, ipv4.ProtocolNumber)
	if err != nil {
		return
	}
	defer c.Close()
	m := dnsmessage.Message{Header: dnsmessage.Header{ID: 7, RecursionDesired: true}, Questions: []dnsmessage.Question{{Name: dnsmessage.MustNewName(name + "."), Type: qt, Class: dnsmessage.ClassINET}}}
	b, _ := m.Pack()
	t := time.Now()
	c.Write(b)
	c.SetReadDeadline(t.Add(6 * time.Second))
	r := make([]byte, 4096)
	n, err := c.Read(r)
	d = time.Since(t)
	if err != nil {
		return
	}
	var x dnsmessage.Message
	if err = x.Unpack(r[:n]); err != nil {
		return
	}
	for _, an := range x.Answers {
		if v, ok := an.Body.(*dnsmessage.AResource); ok {
			ips = append(ips, net.IP(v.A[:]).String())
		}
	}
	return ips, x.RCode.String(), d, nil
}

func TestTun(t *testing.T) {
	initCore(os.Getenv("LAZ_ASSETS"))
	fds, err := unix.Socketpair(unix.AF_UNIX, unix.SOCK_SEQPACKET, 0)
	if err != nil {
		t.Fatal(err)
	}
	s := phone(t, fds[1])
	hc := &http.Client{Timeout: 20 * time.Second, Transport: &http.Transport{DialContext: func(ctx context.Context, _, addr string) (net.Conn, error) {
		h, p, _ := net.SplitHostPort(addr)
		ips, rc, _, err := query(s, h, dnsmessage.TypeA)
		if err != nil || len(ips) == 0 {
			return nil, fmt.Errorf("dns %s: %v %s", h, err, rc)
		}
		var port int
		fmt.Sscan(p, &port)
		return gonet.DialContextTCP(ctx, s, full(ips[0], port), ipv4.ProtocolNumber)
	}}}
	for _, f := range strings.Split(os.Getenv("LAZ_CFG"), ",") {
		cfg, err := os.ReadFile(f)
		if err != nil {
			t.Fatal(err)
		}
		t0 := time.Now()
		if err := startCore(cfg, fds[0]); err != nil {
			t.Fatal(f, err)
		}
		fmt.Printf("== %s: ядро поднялось за %v\n", f, time.Since(t0).Round(time.Millisecond))
		for _, q := range []struct {
			n string
			t dnsmessage.Type
		}{{"example.com", dnsmessage.TypeA}, {"example.com", dnsmessage.TypeA}, {"example.com", dnsmessage.TypeAAAA}, {"example.com", 65}, {"ya.ru", dnsmessage.TypeA}, {"doubleclick.net", dnsmessage.TypeA}} {
			ips, rc, d, err := query(s, q.n, q.t)
			fmt.Printf("  dns %-18s %-6v %v %s %v %v\n", q.n, q.t, ips, rc, d.Round(time.Millisecond), err)
		}
		get := func(u string) {
			b := readStats()
			t := time.Now()
			r, err := hc.Get(u)
			if err != nil {
				fmt.Printf("  GET %-44s ОШИБКА %v (%v)\n", u, err, time.Since(t).Round(time.Millisecond))
				return
			}
			n, e := io.Copy(io.Discard, r.Body)
			r.Body.Close()
			d := time.Since(t)
			hc.CloseIdleConnections()
			time.Sleep(50 * time.Millisecond)
			var via []string
			for k, v := range readStats() {
				if v[1]-b[k][1] > 200 && k != "dns-out" {
					via = append(via, k)
				}
			}
			fmt.Printf("  GET %-44s %d %d КБ за %v (%.0f Мбит/с) %v через %v\n", u, r.StatusCode, n/1024, d.Round(time.Millisecond), float64(n)*8/1e6/d.Seconds(), e, via)
		}
		get("http://cp.cloudflare.com/generate_204")
		get("https://www.google.com/robots.txt")
		get("https://ya.ru/robots.txt")
		get("https://speed.cloudflare.com/__down?bytes=60000000")
		if ips, _, _, _ := query(s, "stun.cloudflare.com", dnsmessage.TypeA); len(ips) > 0 {
			a := full(ips[0], 3478)
			c, _ := gonet.DialUDP(s, nil, &a, ipv4.ProtocolNumber)
			b := make([]byte, 20)
			binary.BigEndian.PutUint16(b, 1)
			binary.BigEndian.PutUint32(b[4:], 0x2112A442)
			copy(b[8:], "lazlazlazlaz")
			t := time.Now()
			c.Write(b)
			c.SetReadDeadline(t.Add(5 * time.Second))
			n, err := c.Read(make([]byte, 500))
			fmt.Printf("  STUN/UDP ответ %d байт %v %v\n", n, time.Since(t).Round(time.Millisecond), err)
			c.Close()
		}
		fmt.Println("  счётчики", readStats())
	}
	t1 := time.Now()
	stopCore()
	fmt.Println("остановка", time.Since(t1).Round(time.Millisecond))
}
