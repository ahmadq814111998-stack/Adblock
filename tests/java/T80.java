import com.mane3.app.Clean;
public class T80 {
  static void eq(String a, String b){ if(!a.equals(b)){System.out.println("FAIL\n "+a+"\n "+b);System.exit(1);} System.out.println("ok "+b); }
  public static void main(String[] x){
    eq(Clean.url("https://youtu.be/dQw4w9WgXcQ?si=AbC123"), "https://youtu.be/dQw4w9WgXcQ");
    eq(Clean.url("https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=42&si=x&pp=y"), "https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=42");
    eq(Clean.url("https://www.instagram.com/reel/C1/?igsh=MWQ1&utm_source=ig_web"), "https://www.instagram.com/reel/C1/");
    eq(Clean.url("https://x.com/a/status/1?s=46&t=abc"), "https://x.com/a/status/1");
    eq(Clean.url("https://shop.com/p?id=5&utm_medium=x&fbclid=y#top"), "https://shop.com/p?id=5#top");
    eq(Clean.url("https://www.google.com/search?q=si&t=1"), "https://www.google.com/search?q=si&t=1");
    eq(Clean.url("https://example.com/a"), "https://example.com/a");
    eq(Clean.text("شوف هذا https://vm.tiktok.com/x/?is_from_webapp=1&sender_device=pc ويا هذا https://a.com/?gclid=1"), "شوف هذا https://vm.tiktok.com/x/ ويا هذا https://a.com/");
  }
}
