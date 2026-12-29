import json,base64,urllib.parse,hashlib,subprocess
U="6f1ab130-a2f1-4ea8-a6ee-a1b03828938a"; PRIV="ICmGJEeQ5w7ORtmuBT1biJScnpYfRjiwFryY6bBt0lM"; PUB="ratgwFgnt835sb0XwVKiM13MyKDZ2dmvX_630oLxUCk"
tls={"certificates":[{"certificateFile":"/var/tmp/w/test/c.pem","keyFile":"/var/tmp/w/test/k.pem"}]}
def vl(port,ss,flow=""): return {"port":port,"listen":"127.0.0.1","protocol":"vless","settings":{"clients":[{"id":U,"flow":flow}],"decryption":"none"},"streamSettings":ss}
inb=[
 vl(7001,{"network":"raw","security":"reality","realitySettings":{"target":"www.cloudflare.com:443","serverNames":["www.cloudflare.com"],"privateKey":PRIV,"shortIds":["ab12"]}},"xtls-rprx-vision"),
 vl(7002,{"network":"ws","security":"tls","tlsSettings":tls,"wsSettings":{"path":"/ws"}}),
 vl(7003,{"network":"grpc","security":"tls","tlsSettings":{**tls,"alpn":["h2"]},"grpcSettings":{"serviceName":"svc"}}),
 vl(7004,{"network":"xhttp","security":"tls","tlsSettings":{**tls,"alpn":["h2"]},"xhttpSettings":{"path":"/x","mode":"auto"}}),
 {"port":7005,"listen":"127.0.0.1","protocol":"trojan","settings":{"clients":[{"password":"p@ss+w/rd"}]},"streamSettings":{"network":"raw","security":"tls","tlsSettings":tls}},
 {"port":7006,"listen":"127.0.0.1","protocol":"shadowsocks","settings":{"method":"2022-blake3-aes-128-gcm","password":"AAAAAAAAAAAAAAAAAAAAAA==","network":"tcp,udp"}},
 {"port":7007,"listen":"127.0.0.1","protocol":"vmess","settings":{"clients":[{"id":U}]},"streamSettings":{"network":"httpupgrade","httpupgradeSettings":{"path":"/hu"}}},
 {"port":7008,"listen":"127.0.0.1","protocol":"hysteria","settings":{"version":2,"clients":[{"auth":"secret"}]},"streamSettings":{"network":"hysteria","security":"tls","tlsSettings":{**tls,"alpn":["h3"]},"hysteriaSettings":{"version":2,"auth":"secret"},"finalmask":{"udp":[{"type":"salamander","settings":{"password":"obfpass"}}]}}},
 {"port":7009,"listen":"127.0.0.1","protocol":"hysteria","settings":{"version":2,"clients":[{"auth":"secret"}]},"streamSettings":{"network":"hysteria","security":"tls","tlsSettings":{**tls,"alpn":["h3"]},"hysteriaSettings":{"version":2,"auth":"secret"}}},
 vl(7010,{"network":"kcp","finalmask":{"udp":[{"type":"mkcp-legacy","settings":{"value":"seed"}}]}}),
 vl(7011,{"network":"raw"}),
 {"port":7012,"listen":"127.0.0.1","protocol":"shadowsocks","settings":{"method":"chacha20-ietf-poly1305","password":"pw:x","network":"tcp,udp"}},
]
json.dump({"log":{"loglevel":"warning","access":"access.log"},"inbounds":inb,"outbounds":[{"protocol":"freedom","tag":"o"}]},open("server.json","w"),indent=1)
q=urllib.parse.quote
vm=base64.b64encode(json.dumps({"v":"2","ps":"🇩🇪 Германия vmess","add":"127.0.0.1","port":"7007","id":U,"aid":"0","net":"httpupgrade","type":"none","host":"","path":"/hu","tls":""}).encode()).decode()
pin=hashlib.sha256(subprocess.run("openssl x509 -in c.pem -outform der",shell=True,capture_output=True).stdout).hexdigest()
L=[f"vless://{U}@127.0.0.1:7001?type=tcp&security=reality&pbk={PUB}&sid=ab12&sni=www.cloudflare.com&fp=chrome&flow=xtls-rprx-vision&encryption=none#{q('🇳🇱 Нидерланды')}?serverDescription={base64.b64encode('Быстрый канал'.encode()).decode()}",
f"vless://{U}@127.0.0.1:7002?type=ws&path=%2Fws&security=tls&sni=test.local&allowInsecure=1#{q('Финляндия WS')}",
f"vless://{U}@127.0.0.1:7003?type=grpc&serviceName=svc&security=tls&sni=test.local&allowInsecure=1#gRPC%20DE",
f"vless://{U}@127.0.0.1:7004?type=xhttp&path=%2Fx&security=tls&sni=test.local&alpn=h2&insecure=1#xhttp",
f"trojan://{q('p@ss+w/rd',safe='')}@127.0.0.1:7005?sni=test.local&allowInsecure=1#trojan",
f"ss://{base64.urlsafe_b64encode(b'2022-blake3-aes-128-gcm:AAAAAAAAAAAAAAAAAAAAAA==').decode().rstrip('=')}@127.0.0.1:7006#ss2022",
"vmess://"+vm,
f"hysteria2://secret@127.0.0.1:7008/?insecure=1&sni=test.local&obfs=salamander&obfs-password=obfpass#{q('🇫🇮 Hy2 obfs')}",
f"hy2://secret@127.0.0.1:7009?sni=test.local&pinSHA256={pin.upper()}#Hy2%20pin",
f"vless://{U}@127.0.0.1:7010?type=kcp&seed=seed&security=none#kcp",
f"vless://{U}@127.0.0.1:7011?security=none&type=tcp#{q('Без шифрования')}",
"ss://"+base64.b64encode(b"chacha20-ietf-poly1305:pw:x@127.0.0.1:7012").decode()+"#ss-old",
f"vless://{U}@127.0.0.1:7999?security=none&type=tcp#{q('Мёртвый порт')}",
"hysteria2://bad@127.0.0.1:7009?sni=test.local&insecure=1#wrong-password",
f"hy2://secret@127.0.0.1:7009,7009-7009?sni=test.local&insecure=1&mport=7009-7009#hop",
"tuic://x@1.1.1.1:443#tuic"]
open("links.txt","w").write("\n".join(L))
# HTTP-«панель»: хедеры Hiddify+Happ
import datetime
open("sub.b64","w").write(base64.b64encode(("#profile-title: из тела\n#announce: base64:"+base64.b64encode("Привет из тела".encode()).decode()+"\n"+"\n".join(L)).encode()).decode())
xj=[{"remarks":"🇸🇪 Швеция JSON","meta":{"serverDescription":"из Remnawave"},"dns":{"servers":["1.1.1.1"]},"inbounds":[{"tag":"socks","port":10808,"protocol":"socks"}],
 "outbounds":[{"tag":"proxy","protocol":"vless","settings":{"vnext":[{"address":"127.0.0.1","port":7011,"users":[{"id":U,"encryption":"none"}]}]},"streamSettings":{"network":"tcp"}},{"tag":"direct","protocol":"freedom"},{"tag":"block","protocol":"blackhole"}],
 "routing":{"domainStrategy":"IPIfNonMatch","rules":[{"type":"field","inboundTag":["socks"],"domain":["geosite:category-ru","geosite:net-takogo"],"outboundTag":"direct"},{"type":"field","ip":["geoip:zz-none"],"outboundTag":"direct"}]}}]
open("xray.json","w").write(json.dumps(xj,ensure_ascii=False))
