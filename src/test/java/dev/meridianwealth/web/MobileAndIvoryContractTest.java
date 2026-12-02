package dev.meridianwealth.web;

import static org.assertj.core.api.Assertions.assertThat;

import dev.meridianwealth.testsupport.StaticPage;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/** Item #56, parte 1: o tema Ivory mantém contraste legível (conta feita sobre os próprios tokens) e o celular tem piso de texto e de alvo de toque. */
class MobileAndIvoryContractTest {
    private static Map<String, String> ivoryTokens() throws IOException {
        Matcher block = Pattern.compile(":root\\[data-theme=\"ivory\"\\]\\{([^}]*)\\}").matcher(StaticPage.file("cosmos.css").replace("\r\n", "\n").replace("\n", ""));
        assertThat(block.find()).as("bloco de tokens do Ivory").isTrue();
        Map<String, String> t = new HashMap<>();
        Matcher m = Pattern.compile("--([a-z0-9-]+):(#[0-9a-fA-F]{6})\\b").matcher(block.group(1));
        while (m.find()) t.put(m.group(1), m.group(2));
        Matcher grad = Pattern.compile("--gold-grad:linear-gradient\\(180deg,(#[0-9a-fA-F]{6}),(#[0-9a-fA-F]{6})\\)").matcher(block.group(1));
        assertThat(grad.find()).as("degradê do botão dourado").isTrue();
        t.put("gold-grad-top", grad.group(1));
        t.put("gold-grad-bottom", grad.group(2));
        return t;
    }

    private static double lum(String hex) {
        double[] c = new double[3];
        for (int i = 0; i < 3; i++) {
            double v = Integer.parseInt(hex.substring(1 + 2 * i, 3 + 2 * i), 16) / 255.0;
            c[i] = v <= 0.03928 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4);
        }
        return 0.2126 * c[0] + 0.7152 * c[1] + 0.0722 * c[2];
    }

    private static double contrast(String a, String b) {
        double x = lum(a), y = lum(b);
        return (Math.max(x, y) + 0.05) / (Math.min(x, y) + 0.05);
    }

    @Test
    void everyIvoryTextTokenIsReadableOnTheCardAndOnThePageBackground() throws IOException {
        Map<String, String> t = ivoryTokens();
        for (String bg : new String[] {"bg", "panel"}) {
            for (String fg : new String[] {"text", "text-2", "text-3", "gold", "up", "down", "info"}) {
                assertThat(contrast(t.get(fg), t.get(bg))).as(fg + " sobre " + bg).isGreaterThanOrEqualTo(4.5);
            }
        }
    }

    @Test
    void theGoldButtonTextIsReadableOnBothEndsOfItsGradientInIvory() throws IOException {
        Map<String, String> t = ivoryTokens();
        assertThat(contrast(t.get("gold-fg"), t.get("gold-grad-top"))).as("topo do degradê").isGreaterThanOrEqualTo(4.5);
        assertThat(contrast(t.get("gold-fg"), t.get("gold-grad-bottom"))).as("base do degradê").isGreaterThanOrEqualTo(4.5);
    }

    @Test
    void darkCardsThatWouldSwallowTheTextAreOverriddenInIvory() throws IOException {
        String css = StaticPage.file("cosmos.css");
        assertThat(css).contains(":root[data-theme=\"ivory\"] .ck-full,:root[data-theme=\"ivory\"] .mw-note,:root[data-theme=\"ivory\"] .mk-btn{background:var(--panel)}")
                .contains(":root[data-theme=\"ivory\"] .cs-title em{background:linear-gradient(90deg,#7a4e00,#9a6508)").contains(":root[data-theme=\"ivory\"] .br-yt");
        for (String card : new String[] {".sv-card", ".sm-card", ".rk-card", ".cr-card", ".op-card", ".mw-card", ".sh-card", ".pf-card", ".ct-card"}) {
            assertThat(css).as("a " + card + " tem fundo próprio no Ivory").contains(":root[data-theme=\"ivory\"] " + card);
        }
    }

    @Test
    void onThePhoneLabelsHaveAFloorOfTwelvePixelsAndTouchTargetsAtLeastFortyTall() throws IOException {
        String css = StaticPage.file("cosmos.css").replace("\r\n", "\n");
        String phone = css.substring(css.indexOf("/* Celular e Ivory (item #56"));
        assertThat(phone).contains("@media(max-width:700px){").contains("font-size:12px").contains(".sh-k{font-size:12px!important}");
        assertThat(phone).contains(".mk-pill,.mk-view,.mk-ranges button,.mk-btn,.sh-cmp,.fchip,.pf-o,.cs-step a,.cs-step button,.cs-btn{min-height:40px}").contains("select{min-height:40px}");
        assertThat(phone).as("o botão de glossário de 16 px ganha área de toque maior sem mudar o desenho").contains("button.gl::after{content:\"\";position:absolute;inset:-12px}");
        assertThat(phone).as(".mute também é texto corrido maior que 12 px: o piso não pode encolhê-lo").doesNotContain(".mute{font-size").doesNotContain(",.mute,");
        assertThat(phone).contains(".acts a,.acts button{display:inline-flex;align-items:center;min-height:36px");
    }

    @Test
    void theViewportMetaAllowsZoomAndNoPageForcesAFixedWidth() throws IOException {
        String html = StaticPage.file("index.html");
        assertThat(html).contains("name=\"viewport\"").contains("width=device-width").doesNotContain("user-scalable=no").doesNotContain("maximum-scale=1");
        assertThat(StaticPage.file("cosmos.css") + StaticPage.file("app.css")).doesNotContainPattern("body\\{[^}]*min-width:\\s*\\d{3,}px");
    }
}
