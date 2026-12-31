/*
 * Phần Messenger lấy từ FacebookGoodies của YMGPwcca
 * (https://github.com/YMGPwcca/FacebookGoodies), giấy phép Apache-2.0.
 * Bindings Messenger 591 lấy chọn lọc từ FacebookGoodies 1.5.6
 * (commit 82dd10b) ở AppPatcher v1.4.5.
 */
package ymg.pwcca.facebookgoodies;

/** Host types and members for Messenger 591.1.0.72.94 (348119570). */
final class Messenger591Bindings {
    private Messenger591Bindings() { }

    static String typeName(String name) {
        return switch (name) {
            case "X.1J7" -> "X.1HM";
            case "X.1JV" -> "X.1Jj";
            case "X.1QY" -> "X.1Uq";
            case "X.2G2" -> "X.2Dl";
            case "X.2ND" -> "X.2KW";
            case "X.2Xn" -> "X.2TL";
            case "X.2i5" -> "X.2ch";
            case "X.2oy" -> "X.2kp";
            case "X.2pG" -> "X.2l8";
            case "X.3AX" -> "X.4YO";
            case "X.3jq" -> "X.3j0";
            case "X.4ap" -> "X.4fc";
            case "X.4p5" -> "X.6sP";
            case "X.4pf" -> "X.5qS";
            case "X.4qF" -> "X.8p4";
            case "X.4uY" -> "X.Plt";
            case "X.56X" -> "X.9F4";
            case "X.5St" -> "X.8v0";
            case "X.5Vn" -> "X.9bf";
            case "X.5Y4" -> "X.6v9";
            case "X.5lI" -> "X.3E7";
            case "X.5o6" -> "X.9OB";
            case "X.6A3" -> "X.Sa7";
            case "X.7oi" -> "X.6we";
            case "X.8iK" -> "X.5TR";
            case "X.Acg" -> "X.AZz";
            case "X.Asc" -> "X.9cR";
            case "X.Av2" -> "X.9fB";
            case "X.Aw0" -> "X.9Xy";
            case "X.Azp" -> "X.A4r";
            case "X.B7B" -> "X.A6l";
            case "X.BBt" -> "X.VcI";
            case "X.BFO" -> "X.AQ1";
            case "X.BaH" -> "X.BaH";
            case "X.Bkv" -> "X.BlY";
            case "X.BsF" -> "X.Bib";
            case "X.Bsh" -> "X.Bj4";
            case "X.Bsi" -> "X.hRT";
            case "X.Buj" -> "X.BcR";
            case "X.BxQ" -> "X.PmO";
            case "X.Fca" -> "X.Fca";
            case "X.Hhk" -> "X.Mft";
            case "X.Hkj" -> "X.MFq";
            case "X.L0x" -> "X.8hF";
            case "X.L3a" -> "X.TZw";
            case "X.Xjj" -> "X.Uqg";
            case "X.Xlm" -> "X.Uul";
            default -> name;
        };
    }

    static String methodName(String owner, String name) {
        return switch (owner + "." + name) {
            case "X.1HM.isPureRender" -> "usesLocalStateContainer";
            case "X.1HM.measure" -> "measureMightNotCacheInternalNode";
            case "X.1Uq.A0g" -> "A0Q";
            case "X.1vO.A02" -> "A01";
            case "X.2KW.A0B" -> "A0A";
            case "X.2KW.A0C" -> "A0B";
            case "X.2KW.A0D" -> "A0C";
            case "X.2KW.BWy" -> "BXp";
            case "X.2KW.DE4" -> "DFm";
            case "X.2TL.CFb" -> "CH0";
            case "X.2TL.DsK" -> "DuF";
            case "X.2ch.A01" -> "A00";
            case "X.2ch.A02" -> "A01";
            case "X.2kp.BTX" -> "BUO";
            case "X.2kp.DBF" -> "DCw";
            case "X.2kp.G3Z" -> "G79";
            case "X.3E7.A01" -> "A00";
            case "X.3E7.A02" -> "A01";
            case "X.3E7.AYu" -> "AZA";
            case "X.4YO.CFb" -> "CH0";
            case "X.4YO.DsK" -> "DuF";
            case "X.4YO.EWl" -> "EZ5";
            case "X.5TR.A04" -> "A06";
            case "X.5qS.B6z" -> "B7e";
            case "X.5qS.BNR" -> "BOE";
            case "X.5qS.CLV" -> "CMy";
            case "X.5qS.CYA" -> "CZh";
            case "X.5qS.DeI" -> "DgA";
            case "X.6sP.A04" -> "A03";
            case "X.6sP.CUI" -> "CVo";
            case "X.6v9.BeP" -> "BfK";
            case "X.6v9.DBM" -> "DD3";
            case "X.6we.CFG" -> "CGf";
            case "X.6we.G9W" -> "GDE";
            case "X.9OB.A0I" -> "A0Q";
            case "X.9Xy.Din" -> "Dkh";
            case "X.9fB.A04" -> "A06";
            case "X.9fB.A05" -> "A07";
            case "X.9fB.A06" -> "A08";
            case "X.9fB.A07" -> "A09";
            case "X.A4r.Afu" -> "Am7";
            case "X.A4r.BvH" -> "BwS";
            case "X.AZz.Ern" -> "EuK";
            case "X.AZz.FgI" -> "FjT";
            case "X.AZz.Fkx" -> "FoG";
            case "X.BcR.CFM" -> "CGl";
            case "X.BcR.DGY" -> "DII";
            case "X.BcR.EWm" -> "EZ6";
            case "X.BcR.EWo" -> "EZ8";
            case "X.Bib.CFM" -> "CGl";
            case "X.Bib.DGW" -> "DIG";
            case "X.Bib.DGY" -> "DII";
            case "X.Bib.EWm" -> "EZ6";
            case "X.Bib.EWo" -> "EZ8";
            case "X.Bj4.A0T" -> "A0P";
            case "X.Bj4.A0U" -> "A0Q";
            case "X.BlY.AY8" -> "AkG";
            case "X.Mft.C7b" -> "C8u";
            case "X.Mft.C8A" -> "C9U";
            case "X.Plt.A03" -> "A01";
            case "X.Plt.A04" -> "A03";
            case "X.Plt.A90" -> "A8x";
            case "X.Plt.CTi" -> "CVE";
            case "X.Plt.CUX" -> "CW3";
            case "X.Plt.D0v" -> "D2a";
            case "X.Plt.DKi" -> "DMT";
            case "X.Plt.Gj0" -> "Gmj";
            case "X.Plt.GjJ" -> "Gn2";
            case "X.Plt.GjK" -> "Gn3";
            case "X.Sa7.CTi" -> "CVE";
            case "X.Sa7.CUI" -> "CVo";
            case "X.Sa7.CUX" -> "CW3";
            case "X.Sa7.D0v" -> "D2a";
            case "X.Sa7.DKi" -> "DMT";
            case "X.Sa7.Cha" -> "Dhy";
            case "X.Sa7.D9Z" -> "EO6";
            case "X.Sa7.Gj0" -> "Gmj";
            case "X.Sa7.GjJ" -> "Gn2";
            case "X.Sa7.GjK" -> "Gn3";
            case "com.facebook.litho.LithoView.A0p" -> "A0r";
            case "com.facebook.litho.LithoView.A14" -> "A16";
            case "com.facebook.litho.ComponentHost.A08" -> "A0N";
            case "com.facebook.litho.ComponentHost.A0U" -> "A0O";
            case "com.facebook.litho.ComponentTree.A0O" -> "A0S";
            case "X.Plt.Cha" -> "Dhy";
            case "X.Plt.D9Z" -> "EO6";
            case "X.TZw.A05" -> "A07";
            case "X.Uqg.EFm" -> "Elf";
            case "X.VcI.BTL" -> "BfK";
            default -> name;
        };
    }

    static String aiTabsName() { return "X.1vh"; }
    static String aiProviderName() { return "X.1vO"; }
    static String aiTabTypeName() { return "X.1ti"; }
}
