import java.net.*;
import java.io.*;
import java.util.regex.*;
import java.util.*;

/**
 * XREAL 社区帖子抓取器
 * 使用登录态 token 抓取 bbs.xreal.cn 帖子列表
 * 
 * 数据来源：页面 SSR 嵌入的 window.__INITIAL_DATA__ JSON
 */
public class XrealCrawler {

    static final String BASE_URL = "https://bbs.xreal.cn";
    static final String TOKEN = "94f0e5e6a233429db4c5be400e2eb471_c83ae351e8018a74982280adec44ddaf_45e3ji";
    // 正则：提取 __INITIAL_DATA__ 中的 JSON
    static final Pattern INIT_DATA_PATTERN = Pattern.compile(
        "window\\.__INITIAL_DATA__\\s*=\\s*(\\{.+?\\});",
        Pattern.DOTALL
    );

    public static void main(String[] args) throws Exception {
        int page = 1;
        if (args.length > 0) {
            page = Integer.parseInt(args[0]);
        }

        System.out.println("=== XREAL 社区帖子抓取 ===");
        System.out.println("页码: " + page);
        System.out.println();

        // 1. 请求页面
        String html = fetchPage(page);
        if (html == null) {
            System.err.println("❌ 页面请求失败");
            return;
        }

        // 2. 提取初始数据 JSON
        String jsonStr = extractInitData(html);
        if (jsonStr == null) {
            System.err.println("❌ 未找到 __INITIAL_DATA__");
            return;
        }

        // 3. 解析并打印帖子
        parseAndPrint(jsonStr);
    }

    /** 请求指定页码的 HTML */
    static String fetchPage(int page) throws Exception {
        String urlStr = BASE_URL + "/?page=" + page;
        URL url = new URL(urlStr);
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setRequestMethod("GET");
        conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36");
        conn.setRequestProperty("Cookie", "user-Token=" + TOKEN);
        conn.setConnectTimeout(10000);
        conn.setReadTimeout(10000);

        int code = conn.getResponseCode();
        if (code != 200) {
            System.err.println("HTTP " + code);
            return null;
        }

        BufferedReader reader = new BufferedReader(new InputStreamReader(conn.getInputStream(), "UTF-8"));
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = reader.readLine()) != null) {
            sb.append(line).append("\n");
        }
        reader.close();
        return sb.toString();
    }

    /** 从 HTML 中提取 __INITIAL_DATA__ JSON 字符串 */
    static String extractInitData(String html) {
        Matcher m = INIT_DATA_PATTERN.matcher(html);
        if (m.find()) {
            return unicodeUnescape(m.group(1));
        }
        return null;
    }

    /** 简单处理 \\uXXXX 转义 */
    static String unicodeUnescape(String s) {
        StringBuilder sb = new StringBuilder(s.length());
        int i = 0;
        while (i < s.length()) {
            char c = s.charAt(i);
            if (c == '\\' && i + 5 < s.length() && s.charAt(i+1) == 'u') {
                int hex = Integer.parseInt(s.substring(i+2, i+6), 16);
                sb.append((char) hex);
                i += 6;
            } else {
                sb.append(c);
                i++;
            }
        }
        return sb.toString();
    }

    /** 手写简易 JSON 解析 + 打印帖子列表 */
    static void parseAndPrint(String json) {
        // 从 JSON 中提取关键字段
        String postListJson = extractObject(json, "\"postList\"");
        if (postListJson == null) {
            System.err.println("❌ 未找到 postList");
            return;
        }

        // 提取分页信息
        String pageJson = extractObject(postListJson, "\"page\"");
        if (pageJson != null) {
            int total = extractInt(pageJson, "\"total\"");
            int totalPage = extractInt(pageJson, "\"totalPage\"");
            int pageIndex = extractInt(pageJson, "\"pageIndex\"");
            int pageSize = extractInt(pageJson, "\"pageSize\"");
            System.out.println("📊 分页: 第" + pageIndex + "/" + totalPage + "页 | 每页" + pageSize + "条 | 共" + total + "帖");
            System.out.println();
        }

        // 提取帖子数组
        String dataArray = extractArray(postListJson, "\"data\"");
        if (dataArray == null) {
            System.err.println("❌ 未找到帖子数据");
            return;
        }

        // 逐个提取帖子对象
        List<String> posts = splitObjects(dataArray);
        System.out.println("📝 共 " + posts.size() + " 个帖子\n");

        for (int i = 0; i < posts.size(); i++) {
            String post = posts.get(i);
            System.out.println("──────────────────────────");
            System.out.println("  #" + (i + 1));

            String subject = extractString(post, "\"subject\"");
            System.out.println("  标题: " + (subject != null ? subject : "N/A"));

            String author = extractString(post, "\"author\"");
            System.out.println("  作者: " + (author != null ? author : "N/A"));

            String type = extractString(post, "\"postTypeDesc\"");
            System.out.println("  类型: " + (type != null ? type : "N/A"));

            String time = extractString(post, "\"createdTime\"");
            System.out.println("  时间: " + (time != null ? time : "N/A"));

            String timeFriendly = extractString(post, "\"createdTimeFriendly\"");
            System.out.println("      (" + (timeFriendly != null ? timeFriendly : "") + ")");

            int views = extractInt(post, "\"viewCount\"");
            int comments = extractInt(post, "\"commentCount\"");
            System.out.println("  👁️ " + views + "  💬 " + comments);

            String sectionName = extractSectionName(post);
            if (sectionName != null) {
                System.out.println("  板块: " + sectionName);
            }

            String id = extractString(post, "\"id\"");
            if (id != null) {
                System.out.println("  🔗 " + BASE_URL + "/post/" + id + "?csr=1");
            }
        }
        System.out.println("──────────────────────────");
    }

    // ========== 手写简易 JSON 提取工具 ==========

    /** 提取对象的某个 key 的字符串值 */
    static String extractString(String json, String key) {
        int idx = json.indexOf(key);
        if (idx < 0) return null;
        idx = json.indexOf(':', idx + key.length());
        if (idx < 0) return null;
        idx = skipWhitespace(json, idx + 1);
        if (idx >= json.length()) return null;
        if (json.charAt(idx) == '"') {
            StringBuilder sb = new StringBuilder();
            idx++;
            while (idx < json.length()) {
                char c = json.charAt(idx);
                if (c == '\\') {
                    idx++;
                    if (idx < json.length()) {
                        char next = json.charAt(idx);
                        if (next == 'u') {
                            if (idx + 4 < json.length()) {
                                int hex = Integer.parseInt(json.substring(idx+1, idx+5), 16);
                                sb.append((char) hex);
                                idx += 4;
                            }
                        } else {
                            sb.append(next);
                        }
                    }
                } else if (c == '"') {
                    break;
                } else {
                    sb.append(c);
                }
                idx++;
            }
            return sb.toString();
        }
        // 数字或其它
        int end = idx;
        while (end < json.length() && (Character.isDigit(json.charAt(end)) || json.charAt(end) == '-')) end++;
        return json.substring(idx, end);
    }

    /** 提取整数 */
    static int extractInt(String json, String key) {
        String val = extractString(json, key);
        if (val == null) return 0;
        try {
            return Integer.parseInt(val);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** 提取一个 {} 对象 */
    static String extractObject(String json, String key) {
        int idx = json.indexOf(key);
        if (idx < 0) return null;
        idx = json.indexOf(':', idx + key.length());
        if (idx < 0) return null;
        idx = skipWhitespace(json, idx + 1);
        if (idx >= json.length() || json.charAt(idx) != '{') return null;
        return extractBalanced(json, idx, '{', '}');
    }

    /** 提取一个 [] 数组 */
    static String extractArray(String json, String key) {
        int idx = json.indexOf(key);
        if (idx < 0) return null;
        idx = json.indexOf(':', idx + key.length());
        if (idx < 0) return null;
        idx = skipWhitespace(json, idx + 1);
        if (idx >= json.length() || json.charAt(idx) != '[') return null;
        return extractBalanced(json, idx, '[', ']');
    }

    /** 提取平衡括号内容 */
    static String extractBalanced(String json, int start, char open, char close) {
        int depth = 0;
        boolean inStr = false;
        int i = start;
        while (i < json.length()) {
            char c = json.charAt(i);
            if (inStr) {
                if (c == '\\') i++;
                else if (c == '"') inStr = false;
            } else {
                if (c == '"') inStr = true;
                else if (c == open) depth++;
                else if (c == close) {
                    depth--;
                    if (depth == 0) {
                        return json.substring(start, i + 1);
                    }
                }
            }
            i++;
        }
        return null;
    }

    /** 从数组中分割出各个对象 */
    static List<String> splitObjects(String array) {
        List<String> result = new ArrayList<>();
        int idx = array.indexOf('[');
        if (idx < 0) return result;
        int i = idx + 1;
        while (i < array.length()) {
            i = skipWhitespace(array, i);
            if (i >= array.length() || array.charAt(i) == ']') break;
            if (array.charAt(i) == '{') {
                String obj = extractBalanced(array, i, '{', '}');
                if (obj != null) {
                    result.add(obj);
                    i += obj.length();
                } else {
                    break;
                }
            } else {
                i++;
            }
        }
        return result;
    }

    /** 提取板块名称 */
    static String extractSectionName(String post) {
        String sectionList = extractArray(post, "\"sectionList\"");
        if (sectionList == null || sectionList.equals("[]")) return null;
        List<String> sections = splitObjects(sectionList);
        if (sections.isEmpty()) return null;
        return extractString(sections.get(0), "\"subject\"");
    }

    static int skipWhitespace(String s, int start) {
        int i = start;
        while (i < s.length() && (s.charAt(i) == ' ' || s.charAt(i) == '\n' || s.charAt(i) == '\r' || s.charAt(i) == '\t'))
            i++;
        return i;
    }
}
