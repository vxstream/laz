// geo: собирает компактные geosite/geoip для APK.
// geo <dlc.dat> <ru_geosite.dat> <ru_geoip.dat> <outdir>
package main

import (
	"fmt"
	"os"
	"path/filepath"
	"strings"

	"github.com/xtls/xray-core/common/geodata"
	"google.golang.org/protobuf/proto"
)

func must(e error) {
	if e != nil {
		panic(e)
	}
}
func main() {
	var dlc, ru, res geodata.GeoSiteList
	rd := func(p string, m proto.Message) { b, e := os.ReadFile(p); must(e); must(proto.Unmarshal(b, m)) }
	if len(os.Args) == 3 && os.Args[1] == "list" {
		if strings.Contains(os.Args[2], "geoip") {
			var g geodata.GeoIPList
			rd(os.Args[2], &g)
			for _, e := range g.Entry {
				fmt.Println(e.Code, len(e.Cidr), proto.Size(e))
			}
			return
		}
		rd(os.Args[2], &res)
		for _, e := range res.Entry {
			fmt.Println(e.Code, len(e.Domain), proto.Size(e))
		}
		return
	}
	rd(os.Args[1], &dlc)
	rd(os.Args[2], &ru)
	have := map[string]bool{}
	for _, e := range ru.Entry {
		c := strings.ToLower(e.Code)
		if c == "ru-available-only-inside" || c == "ru-blocked" {
			res.Entry = append(res.Entry, e)
			have[c] = true
		}
	}
	for _, e := range dlc.Entry {
		if !have[strings.ToLower(e.Code)] {
			res.Entry = append(res.Entry, e)
		}
	}
	b, e := proto.Marshal(&res)
	must(e)
	must(os.WriteFile(filepath.Join(os.Args[4], "geosite.dat"), b, 0o644))
	var gi, go2 geodata.GeoIPList
	rd(os.Args[3], &gi)
	keep := map[string]bool{}
	for _, c := range strings.Fields("private ru by kz ua uz am ge kg cn ir tr telegram google cloudflare facebook twitter netflix ru-blocked ru-whitelist discord meta youtube") {
		keep[c] = true
	}
	for _, e := range gi.Entry {
		if keep[strings.ToLower(e.Code)] {
			go2.Entry = append(go2.Entry, e)
			fmt.Println("geoip", e.Code, len(e.Cidr))
		}
	}
	b, e = proto.Marshal(&go2)
	must(e)
	must(os.WriteFile(filepath.Join(os.Args[4], "geoip.dat"), b, 0o644))
}
