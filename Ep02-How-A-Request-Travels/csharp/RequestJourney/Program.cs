using System.Diagnostics;
using System.Net;
using System.Net.Security;
using System.Net.Sockets;
using System.Security.Cryptography.X509Certificates;
using System.Text;

var host = args.Length > 0 ? args[0] : "learn.microsoft.com";
var sw = Stopwatch.StartNew();

// 1. DNS: name -> IP
var ips = await Dns.GetHostAddressesAsync(host);
Console.WriteLine($"DNS  {sw.ElapsedMilliseconds,5} ms  -> {ips[0]}");

// 2. TCP: three-way handshake
sw.Restart();
using var tcp = new TcpClient();
await tcp.ConnectAsync(ips[0], 443);
Console.WriteLine($"TCP  {sw.ElapsedMilliseconds,5} ms");

// 3. TLS: certificate + shared key
sw.Restart();
using var ssl = new SslStream(tcp.GetStream());
await ssl.AuthenticateAsClientAsync(host);
var cert = new X509Certificate2(ssl.RemoteCertificate!);
Console.WriteLine($"TLS  {sw.ElapsedMilliseconds,5} ms  {ssl.SslProtocol}, valid to {cert.NotAfter:d}");

// 4. HTTP: send GET, read the status line
sw.Restart();
var req = $"GET / HTTP/1.1\r\nHost: {host}\r\nConnection: close\r\n\r\n";
await ssl.WriteAsync(Encoding.ASCII.GetBytes(req));
var status = await new StreamReader(ssl).ReadLineAsync();
Console.WriteLine($"HTTP {sw.ElapsedMilliseconds,5} ms  {status}");