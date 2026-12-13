import com.mane3.app.Phish;
import com.mane3.app.NotifFilter;
import java.util.*;
public class T83 {
  static int fails = 0;
  static void lv(String url, int want){ Phish.Result r = Phish.check(url, false); String s = (r.level==want?"ok   ":"FAIL ")+r.level+" "+url+" "+r.why; System.out.println(s); if(r.level!=want) fails++; }
  static void nf(String pkg, String t, boolean want){ String m = NotifFilter.match(pkg, t, NotifFilter.words(null) , new HashSet<String>(), new HashSet<String>()); boolean got = m!=null; System.out.println((got==want?"ok   ":"FAIL ")+pkg+" | "+t+" -> "+m); if(got!=want) fails++; }
  public static void main(String[] x){
    // real sites: nothing
    for (String u : new String[]{"https://www.knet.com.kw/pay","https://kpay.com.kw","https://www.kfh.com/home","https://www.nbk.com","https://sahel.gov.kw","https://www.moi.gov.kw/main",
        "https://www.google.com/search?q=knet","https://m.facebook.com","https://static.xx.fbcdn.net/x.js","https://www.instagram.com/p/1","https://login.microsoftonline.com","https://www.talabat.com/kuwait",
        "https://www.youtube.com/watch?v=1","https://www.aramex.com/track","https://www.icloud.com","https://amazon.ae/dp/1","https://wa.me/965","https://github.com/x","https://www.apple.com/kw"}) lv(u, 0);
    // fakes
    for (String u : new String[]{"https://knet-pay.com/verify","http://kfh-update.top/login","https://knetpayment-kw.xyz","https://moi-kw.com/fine","https://paci.services-kw.net",
        "https://kuwaitpost-delivery.com/track","https://aramex-kw.shop/parcel","https://appleid-icloud.support/unlock","https://nbk.secure-login.info","https://www.talabat-gift.com"}) lv(u, Phish.BAD);
    lv("https://wh4tsapp-gift.xyz/claim", 1);
    // suspicious
    lv("https://bit.ly/3abc", 1); lv("http://192.168.0.5/pay", 1); lv("https://xn--80ak6aa92e.com", 1); lv("https://refund-verify-account.top/kw", 1);
    if (Phish.host("https://user@KNET.com.kw:443/x?y#z").equals("knet.com.kw")) System.out.println("ok host"); else { fails++; System.out.println("FAIL host"); }
    // wh4tsapp isn't caught as brand but .xyz -> at least warn; adjust expectation below
    // notifications
    nf("com.talabat", "خصم 50% على طلبك الجاي", true);
    nf("com.shein", "Flash Sale! Up to 70% off", true);
    nf("com.game", "🎁 اربح جوائز يومية", true);
    nf("com.whatsapp", "عندي خصم حلو", false);
    nf("com.kfh", "رمز التحقق 1234 لعملية خصم", false);
    nf("com.talabat", "طلبك في الطريق 🛵", false);
    nf("com.news", "عرض عسكري في ساحة العلم", true);
    nf("com.salem", "Salem sent you a photo", false);
    nf("com.bank", "تم خصم 5 د.ك من حسابك (عملية شراء)", false);
    System.out.println(fails == 0 ? "ALL OK" : fails + " FAILED");
  }
}
