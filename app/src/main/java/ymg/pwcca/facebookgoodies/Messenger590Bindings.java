/*
 * Phần Messenger lấy từ FacebookGoodies của YMGPwcca
 * (https://github.com/YMGPwcca/FacebookGoodies), giấy phép Apache-2.0.
 * Bản quyền thuộc tác giả gốc; xem LICENSE-FacebookGoodies.txt ở thư mục gốc
 * project. Đã sửa để chạy trên libxposed API 102 của AppPatcher (lớp đệm
 * de.robv.android.xposed) và đọc cài đặt từ remote preferences thay cho
 * ContentProvider của bản gốc.
 */
package ymg.pwcca.facebookgoodies;

/** Host types and members for Messenger 590.0.0.61.199 (348023593). */
final class Messenger590Bindings {
    private Messenger590Bindings() { }

    static String typeName(String name) {
        return switch (name) {
            case "X.1J7" -> "X.1HR";
            case "X.1QY" -> "X.1NM";
            case "X.2G2" -> "X.2I5";
            case "X.2ND" -> "X.2SX";
            case "X.2Xn" -> "X.2d8";
            case "X.2i5" -> "X.2rM";
            case "X.2oy" -> "X.2eR";
            case "X.2pG" -> "X.2en";
            case "X.3AX" -> "X.4QX";
            case "X.3jq" -> "X.3jx";
            case "X.4ap" -> "X.4jJ";
            case "X.4p5" -> "X.6m1";
            case "X.4pf" -> "X.6gR";
            case "X.4qF" -> "X.94M";
            case "X.4uY" -> "X.T6N";
            case "X.56X" -> "X.9oG";
            case "X.5St" -> "X.9P2";
            case "X.5Vn" -> "X.9yK";
            case "X.5Y4" -> "X.6p3";
            case "X.5lI" -> "X.My6";
            case "X.5o6" -> "X.9H5";
            case "X.6A3" -> "X.Vsb";
            case "X.7oi" -> "X.6fW";
            case "X.8iK" -> "X.5Qi";
            case "X.Asc" -> "X.A1U";
            case "X.Av1" -> "X.A3m";
            case "X.Av2" -> "X.A3n";
            case "X.Aw0" -> "X.A4W";
            case "X.Azp" -> "X.AS6";
            case "X.B7B" -> "X.AJg";
            case "X.BBt" -> "X.VsY";
            case "X.BFO" -> "X.AMc";
            case "X.Bkv" -> "X.BoI";
            case "X.BsF" -> "X.Bkc";
            case "X.Bsh" -> "X.Bl6";
            case "X.Bsi" -> "X.Bl7";
            case "X.Buj" -> "X.BvN";
            case "X.BxQ" -> "X.T6r";
            case "X.Hhk" -> "X.Sy3";
            case "X.Hkj" -> "X.5IS";
            case "X.L0x" -> "X.8dr";
            case "X.L3a" -> "X.NxF";
            case "X.Xjj" -> "X.SCP";
            case "X.Xlm" -> "X.SKx";
            default -> name;
        };
    }

    static String methodName(String owner, String name) {
        return switch (owner + "." + name) {
            case "X.SCP.EFm" -> "EjH";
            case "X.BoI.AY8" -> "Ajt";
            case "X.Vsb.Cha" -> "Dg4";
            case "X.Vsb.D9Z", "X.T6N.D9Z" -> "ELu";
            case "X.Bl6.A0T" -> "A0P";
            case "X.Bl6.A0U", "X.9H5.A0I" -> "A0Q";
            case "X.AS6.Afu" -> "Alk";
            case "X.VsY.BTL" -> "BeP";
            case "com.facebook.litho.ComponentHost.A08" -> "A0Q";
            case "com.facebook.litho.ComponentHost.A0U" -> "A0d";
            case "com.facebook.litho.ComponentTree.A0O" -> "A0S";
            case "com.facebook.litho.LithoView.A0p" -> "A0t";
            case "com.facebook.litho.LithoView.A14" -> "A18";
            default -> name;
        };
    }
}
