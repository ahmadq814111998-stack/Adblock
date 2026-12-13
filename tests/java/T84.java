import com.mane3.app.CallBlocker;
import java.util.*;
public class T84 {
  static int f=0;
  static void eq(Object a, Object b, String m){ boolean ok = Objects.equals(a,b); System.out.println((ok?"ok   ":"FAIL ")+m+" -> "+a); if(!ok) f++; }
  public static void main(String[] x){
    eq(CallBlocker.norm("99887766"), "+96599887766", "local 8");
    eq(CallBlocker.norm("0096599887766"), "+96599887766", "00965");
    eq(CallBlocker.norm("+44 7700-900123"), "+447700900123", "uk");
    eq(CallBlocker.international("+96599887766"), false, "kw not intl");
    eq(CallBlocker.international("+923001234567"), true, "pk intl");
    eq(CallBlocker.international("1800"), false, "short");
    Set<String> none = new HashSet<>(), bl = new HashSet<>(Arrays.asList("+234*", "+96550000000")), al = new HashSet<>(Arrays.asList("+447700900123"));
    eq(CallBlocker.decide("+2348012345678", false, true, false, false, bl, none) != null, true, "prefix block");
    eq(CallBlocker.decide("50000000", true, true, true, false, bl, none) != null, true, "blocked local even if contact");
    eq(CallBlocker.decide("+447700900123", false, true, true, false, none, al), null, "allowed intl");
    eq(CallBlocker.decide("+923001234567", true, true, true, false, none, none), null, "intl contact rings");
    eq(CallBlocker.decide("+923001234567", false, true, true, false, none, none) != null, true, "intl unknown cut");
    eq(CallBlocker.decide("+923001234567", false, true, false, false, none, none), null, "intl off");
    eq(CallBlocker.decide("", false, true, true, false, none, none) != null, true, "hidden cut");
    eq(CallBlocker.decide("", false, false, true, false, none, none), null, "hidden off");
    eq(CallBlocker.decide("99887766", false, true, true, false, none, none), null, "kw unknown rings");
    eq(CallBlocker.decide("99887766", false, true, true, true, none, none) != null, true, "strict unknown");
    System.out.println(f==0?"ALL OK":f+" FAILED");
  }
}
