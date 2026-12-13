import com.mane3.app.*;
import java.util.*;
public class T79 {
  static void ok(boolean b, String m){ if(!b){System.out.println("FAIL "+m);System.exit(1);} System.out.println("ok "+m); }
  public static void main(String[] a) throws Exception {
    ok("forcesafesearch.google.com".equals(Safe.target("www.google.com.kw")),"google kw");
    ok("forcesafesearch.google.com".equals(Safe.target("google.com")),"google");
    ok(Safe.target("mail.google.com")==null,"mail untouched");
    ok(Safe.target("googleapis.com")==null,"apis untouched");
    ok("restrictmoderate.youtube.com".equals(Safe.target("m.youtube.com")),"yt");
    ok(Safe.target("i.ytimg.com")==null,"ytimg");
    // build a query, a fake upstream answer with 2 A records, and rewrite
    byte[] q = Dns.makeQuery("www.google.com", 1);
    byte[] up = Dns.answerWith(Dns.makeQuery("forcesafesearch.google.com",1), Arrays.asList(new byte[]{(byte)216,(byte)239,38,120}, new byte[]{1,2,3,4}), 300);
    List<byte[]> ips = Dns.addrs(up, 1);
    ok(ips.size()==2 && (ips.get(0)[0]&0xFF)==216, "addrs");
    q[0]=0x12; q[1]=0x34;
    byte[] ans = Dns.answerWith(q, ips, 300);
    ok(ans[0]==0x12 && ans[1]==0x34 && (ans[3]&0xF)==0 && ans[7]==2, "answer header");
    ok(Dns.addrs(ans,1).size()==2 && !Dns.looksBlocked(ans), "answer parses");
    byte[] q6 = Dns.makeQuery("youtube.com", 28);
    byte[] a6 = Dns.answerWith(q6, ips, 300);
    ok(a6[7]==0, "AAAA with only v4 → empty");
    // HTTP reader
    String r1 = "HTTP/1.1 200 OK\r\nContent-Type: application/dns-message\r\nContent-Length: 3\r\n\r\nabc";
    ok(new String(Doh.readResponse(new java.io.ByteArrayInputStream(r1.getBytes()))).equals("abc"), "content-length");
    String r2 = "HTTP/1.1 200 OK\r\nTransfer-Encoding: chunked\r\n\r\n2\r\nab\r\n1;x\r\nc\r\n0\r\n\r\nNEXT";
    java.io.ByteArrayInputStream in = new java.io.ByteArrayInputStream(r2.getBytes());
    ok(new String(Doh.readResponse(in)).equals("abc") && in.available()==4, "chunked + keep-alive boundary");
    try { Doh.readResponse(new java.io.ByteArrayInputStream("HTTP/1.1 400 Bad\r\nContent-Length: 0\r\n\r\n".getBytes())); ok(false,"400"); } catch(Exception e){ ok(true,"400 throws"); }
  }
}
