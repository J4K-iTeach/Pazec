package com.j4k.pazec;

import java.util.ArrayList;
import java.util.List;

/** Built-in Pazec User-Agent device library. */
public final class UserAgents {
    public static final class Entry {
        public final String category;
        public final String label;
        public final String userAgent;
        public final boolean desktop;

        Entry(String category, String label, String userAgent, boolean desktop) {
            this.category = category;
            this.label = label;
            this.userAgent = userAgent;
            this.desktop = desktop;
        }
    }

    private UserAgents() {}

    public static List<Entry> all() {
        List<Entry> list = new ArrayList<>();

        // Android phones
        add(list, "Android phones", "Samsung Galaxy S24 Ultra",
                "Mozilla/5.0 (Linux; Android 14; SM-S928B) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36", false);
        add(list, "Android phones", "Samsung Galaxy S23",
                "Mozilla/5.0 (Linux; Android 14; SM-S911B) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36", false);
        add(list, "Android phones", "Samsung Galaxy Z Fold 5",
                "Mozilla/5.0 (Linux; Android 14; SM-F946B) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36", false);
        add(list, "Android phones", "Google Pixel 9 Pro",
                "Mozilla/5.0 (Linux; Android 15; Pixel 9 Pro) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36", false);
        add(list, "Android phones", "Google Pixel 8",
                "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36", false);
        add(list, "Android phones", "Xiaomi 14",
                "Mozilla/5.0 (Linux; Android 14; 23127PN0CC) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36", false);
        add(list, "Android phones", "Redmi Note 13",
                "Mozilla/5.0 (Linux; Android 13; 23124RA7EO) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36", false);
        add(list, "Android phones", "OnePlus 12",
                "Mozilla/5.0 (Linux; Android 14; CPH2581) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36", false);
        add(list, "Android phones", "OPPO Find X7",
                "Mozilla/5.0 (Linux; Android 14; PHZ110) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36", false);
        add(list, "Android phones", "vivo X100",
                "Mozilla/5.0 (Linux; Android 14; V2309A) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36", false);
        add(list, "Android phones", "realme GT 6",
                "Mozilla/5.0 (Linux; Android 14; RMX3851) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36", false);
        add(list, "Android phones", "Infinix Hot 40",
                "Mozilla/5.0 (Linux; Android 13; Infinix X6836) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36", false);
        add(list, "Android phones", "TECNO Spark 20",
                "Mozilla/5.0 (Linux; Android 13; TECNO KJ5) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36", false);
        add(list, "Android phones", "Huawei P60 Pro",
                "Mozilla/5.0 (Linux; Android 13; MNA-AL00) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36", false);
        add(list, "Android phones", "Sony Xperia 1 V",
                "Mozilla/5.0 (Linux; Android 14; XQ-DQ72) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36", false);
        add(list, "Android phones", "ASUS ROG Phone 8",
                "Mozilla/5.0 (Linux; Android 14; ASUS_AI2401) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36", false);
        add(list, "Android phones", "Firefox Android",
                "Mozilla/5.0 (Android 14; Mobile; rv:131.0) Gecko/131.0 Firefox/131.0", false);

        // iPhone / iPad
        add(list, "iPhone and iPad", "iPhone 16 Pro Max",
                "Mozilla/5.0 (iPhone; CPU iPhone OS 18_1 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.1 Mobile/15E148 Safari/604.1", false);
        add(list, "iPhone and iPad", "iPhone 15 Pro",
                "Mozilla/5.0 (iPhone; CPU iPhone OS 17_4 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.4 Mobile/15E148 Safari/604.1", false);
        add(list, "iPhone and iPad", "iPhone 14",
                "Mozilla/5.0 (iPhone; CPU iPhone OS 16_6 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/16.6 Mobile/15E148 Safari/604.1", false);
        add(list, "iPhone and iPad", "iPhone 13",
                "Mozilla/5.0 (iPhone; CPU iPhone OS 15_6 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/15.6 Mobile/15E148 Safari/604.1", false);
        add(list, "iPhone and iPad", "iPhone SE",
                "Mozilla/5.0 (iPhone; CPU iPhone OS 17_4 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.4 Mobile/15E148 Safari/604.1", false);
        add(list, "iPhone and iPad", "iPad Pro 13",
                "Mozilla/5.0 (iPad; CPU OS 18_1 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.1 Mobile/15E148 Safari/604.1", true);
        add(list, "iPhone and iPad", "iPad Air",
                "Mozilla/5.0 (iPad; CPU OS 17_4 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.4 Mobile/15E148 Safari/604.1", true);
        add(list, "iPhone and iPad", "iPad mini",
                "Mozilla/5.0 (iPad; CPU OS 17_4 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.4 Mobile/15E148 Safari/604.1", false);

        // Tablets
        add(list, "Tablets", "Samsung Galaxy Tab S9",
                "Mozilla/5.0 (Linux; Android 14; SM-X710) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36", true);
        add(list, "Tablets", "Xiaomi Pad 6",
                "Mozilla/5.0 (Linux; Android 13; 23043RP34G) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36", true);
        add(list, "Tablets", "Amazon Fire HD 10",
                "Mozilla/5.0 (Linux; Android 11; KFTRWI) AppleWebKit/537.36 (KHTML, like Gecko) Silk/131.0.0.0 Safari/537.36", true);

        // Desktop
        add(list, "Desktop", "Windows 11 Chrome",
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36", true);
        add(list, "Desktop", "Windows 11 Edge",
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36 Edg/131.0.0.0", true);
        add(list, "Desktop", "Windows Firefox",
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:131.0) Gecko/20100101 Firefox/131.0", true);
        add(list, "Desktop", "macOS Safari",
                "Mozilla/5.0 (Macintosh; Intel Mac OS X 14_6) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.6 Safari/605.1.15", true);
        add(list, "Desktop", "macOS Chrome",
                "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36", true);
        add(list, "Desktop", "macOS Firefox",
                "Mozilla/5.0 (Macintosh; Intel Mac OS X 14.6; rv:131.0) Gecko/20100101 Firefox/131.0", true);
        add(list, "Desktop", "Linux Chrome",
                "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36", true);
        add(list, "Desktop", "Linux Firefox",
                "Mozilla/5.0 (X11; Linux x86_64; rv:131.0) Gecko/20100101 Firefox/131.0", true);
        add(list, "Desktop", "ChromeOS Chromebook",
                "Mozilla/5.0 (X11; CrOS x86_64 14541.0.0) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36", true);

        // TV and consoles
        add(list, "TV and consoles", "Android TV",
                "Mozilla/5.0 (Linux; Android 12; Android TV) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36", true);
        add(list, "TV and consoles", "Samsung Smart TV",
                "Mozilla/5.0 (SMART-TV; Linux; Tizen 7.0) AppleWebkit/537.36 (KHTML, like Gecko) SamsungBrowser/6.0 TV Safari/537.36", true);
        add(list, "TV and consoles", "LG webOS TV",
                "Mozilla/5.0 (Web0S; Linux/SmartTV) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/108.0.0.0 Safari/537.36 WebAppManager", true);
        add(list, "TV and consoles", "Apple TV",
                "Mozilla/5.0 (Apple TV; CPU OS 17_4 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.4 Safari/605.1.15", true);
        add(list, "TV and consoles", "PlayStation 5",
                "Mozilla/5.0 (PlayStation; PlayStation 5/24.06) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/16.0 Safari/605.1.15", true);
        add(list, "TV and consoles", "Xbox Series X",
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64; Xbox; Xbox Series X) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36 Edg/131.0.0.0", true);
        add(list, "TV and consoles", "Nintendo Switch",
                "Mozilla/5.0 (Nintendo Switch; WifiWebAuthApplet) AppleWebKit/609.4 (KHTML, like Gecko) NF/6.0.2.21.3 NintendoBrowser/5.1.0.22474", false);

        // Testing tools / crawlers
        add(list, "Testing", "Googlebot Smartphone",
                "Mozilla/5.0 (Linux; Android 6.0.1; Nexus 5X Build/MMB29P) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36 (compatible; Googlebot/2.1; +http://www.google.com/bot.html)", false);
        add(list, "Testing", "Bingbot",
                "Mozilla/5.0 (compatible; bingbot/2.0; +http://www.bing.com/bingbot.htm)", true);
        add(list, "Testing", "cURL",
                "curl/8.10.1", true);
        add(list, "Testing", "Python requests",
                "python-requests/2.32.3", true);
        add(list, "Testing", "Postman",
                "PostmanRuntime/7.42.0", true);

        return list;
    }

    private static void add(List<Entry> list, String category, String label, String ua, boolean desktop) {
        list.add(new Entry(category, label, ua, desktop));
    }
}
