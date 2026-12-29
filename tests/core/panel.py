import http.server,base64,json
class H(http.server.BaseHTTPRequestHandler):
    def log_message(s,*a): pass
    def do_GET(s):
        if s.path.startswith('/dead'): s.send_response(502); s.end_headers(); return
        ua=s.headers.get('User-Agent',''); open('ua.log','a').write(json.dumps(dict(s.headers))+"\n")
        body=open('xray.json' if s.path.startswith('/json') else 'sub.b64').read()
        if s.path.startswith('/picky') and 'Happ' not in ua: body="<html>open in Happ</html>"
        s.send_response(200)
        r=base64.b64encode(json.dumps({"Name":"RU-direct","GlobalProxy":"true","RemoteDNSType":"DoH","RemoteDNSDomain":"https://8.8.8.8/dns-query","DomesticDNSType":"DoU","DomesticDNSIP":"77.88.8.8","DirectSites":["geosite:category-ru","domain:example.ru"],"DirectIp":["geoip:private"],"BlockSites":["geosite:category-ads-all"],"FakeDNS":False}).encode()).decode()
        for k,v in {"profile-title":"base64:"+base64.b64encode("Суперсеть".encode()).decode(),"subscription-userinfo":"upload=1073741824; download=53687091200; total=214748364800; expire=1798000000","profile-update-interval":"6","support-url":"https://t.me/x","profile-web-page-url":"https://ex.am/ple","routing":"happ://routing/onadd/"+r,"per-app-proxy-mode":"bypass","per-app-proxy-list":"ru.foo,com.bar","sub-info-text":"Скидка 20%","sub-info-color":"green"}.items(): s.send_header(k,v.encode().decode('latin-1'))
        s.end_headers(); s.wfile.write(body.encode())
http.server.ThreadingHTTPServer(('127.0.0.1',7100),H).serve_forever()
