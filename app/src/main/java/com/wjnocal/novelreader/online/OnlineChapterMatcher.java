package com.wjnocal.novelreader.online;

import com.wjnocal.novelreader.data.ChapterEntity;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Align the end of a local book with another site's catalog, never with its row count. */
final class OnlineChapterMatcher {
    private static final String DIGITS = "[0-9零〇一二两三四五六七八九十百千万]+";
    private static final Pattern VOLUME = Pattern.compile("^第\\s*(" + DIGITS + ")\\s*卷[\\s:、-]*");
    private static final Pattern NUMBER = Pattern.compile(
            "^(?:第?\\s*(" + DIGITS + ")\\s*[章节回話话]|(?:chapter|chap\\.?|ch\\.?)\\s*(\\d+)|(\\d+)(?:[、.:：\\s]|$))");
    private static final Pattern PART = Pattern.compile("[（(【\\[]([上中下])[）)】\\]]$");
    private static final Pattern SUFFIX = Pattern.compile(
            "[（(【\\[](?:求月票|求订阅|求推荐票|求票|本章完|第\\d+页)[^）)】\\]]*[）)】\\]]$");
    private static final Pattern NOTICE = Pattern.compile("^(?:请假条?|请假一天|今天请假|更新说明|上架感言|通知|暂停更新)[!！。]*$");
    private static final Pattern SYMBOLS = Pattern.compile("[\\p{P}\\p{Z}\\s]+");

    static String title(String raw) {
        return Normalizer.normalize(OnlineBookResult.clean(raw), Normalizer.Form.NFKC)
                .replaceFirst("^《(.+)》$", "$1").trim();
    }

    static String author(String raw) {
        String name = Normalizer.normalize(OnlineBookResult.clean(raw), Normalizer.Form.NFKC)
                .replaceFirst("^作\\s*者\\s*:\\s*", "").trim();
        return name.matches("(?i)未知作者|未知|佚名|匿名|无名氏|暂无|本地\\s*(TXT|EPUB)|unknown|null|[-—]+")
                ? "" : name;
    }

    static boolean matches(String localTitle, String localAuthor, String remoteTitle, String remoteAuthor) {
        String expectedTitle = title(localTitle);
        String expectedAuthor = author(localAuthor);
        return !expectedTitle.isEmpty() && expectedTitle.equals(title(remoteTitle))
                && !expectedAuthor.isEmpty() && expectedAuthor.equals(author(remoteAuthor));
    }

    // Compare a short run of chapters instead of requiring the final title to be unique.
    static List<OnlineBookClient.OnlineChapterRef> additions(List<ChapterEntity> local,
                                                            List<OnlineBookClient.OnlineChapterRef> remote) {
        if (local.isEmpty() || remote.isEmpty()) throw new IllegalStateException("本地或书源目录为空");
        Name[] saved = new Name[local.size()];
        Name[] online = new Name[remote.size()];
        Set<String> known = new HashSet<>();
        for (int i = 0; i < saved.length; i++) {
            saved[i] = new Name(local.get(i).title);
            known.add(saved[i].key);
        }
        for (int i = 0; i < online.length; i++) online[i] = new Name(remote.get(i).title);

        int last = lastChapter(saved);
        int anchor = locate(saved, last, online);
        if (anchor < 0) {
            // A slower site often ends several chapters before the local copy.
            if (locate(online, lastChapter(online), saved) >= 0) return new ArrayList<>();
            throw new IllegalStateException("本地末章「" + local.get(last).title + "」与书源末章「"
                    + remote.get(remote.size() - 1).title + "」未能对齐，请换个书源");
        }

        List<OnlineBookClient.OnlineChapterRef> extra = new ArrayList<>();
        Name previous = online[anchor];
        // Chapter numbers can be offset in either direction. Continue in this site's numbering.
        int number = previous.number;
        for (int i = anchor + 1; i < online.length; i++) {
            Name next = online[i];
            if (next.notice || next.key.isEmpty()) continue;
            if (previous.key.equals(next.key)) continue;
            boolean split = next.number == number && previous.nextPart(next);
            boolean newVolume = next.volume > 0 && next.volume > previous.volume && next.number == 1;
            if (known.contains(next.key) || (number > 0 && next.number > 0
                    && next.number != number + 1 && !split && !newVolume)) {
                // Never jump over a hole. Keep any confirmed prefix for this update.
                if (!extra.isEmpty()) break;
                throw new IllegalStateException("「" + remote.get(anchor).title + "」之后是「"
                        + remote.get(i).title + "」，章节重复或不连续，请换个书源");
            }
            extra.add(remote.get(i));
            known.add(next.key);
            if (next.number > 0) number = next.number;
            previous = next;
        }
        return extra;
    }

    private static int lastChapter(Name[] names) {
        int i = names.length - 1;
        while (i > 0 && names[i].notice) i--;
        return i;
    }

    private static int locate(Name[] from, int last, Name[] in) {
        Name tail = from[last];
        if (tail.notice || tail.key.isEmpty()) return -1;
        // Match the actual chapter name across the whole catalog before considering numbers.
        // A same-number chapter with a different name can be hundreds of rows off.
        if (tail.hasTitle()) {
            int bestTitle = -1, bestContext = -1, candidates = 0;
            for (int i = 0; i < in.length; i++) {
                if (!tail.sameTitle(in[i])) continue;
                candidates++;
                int context = titleContext(from, last, in, i);
                if (context > bestContext) {
                    bestTitle = i;
                    bestContext = context;
                } else if (context == bestContext) {
                    bestTitle = -1;
                }
            }
            // Repeated titles require a unique match in the preceding chapters.
            if (candidates > 1 || bestContext > 0) return bestTitle;
            if (bestTitle >= 0 && tail.key.equals(in[bestTitle].key)) return bestTitle;
            if (bestTitle >= 0 && tail.subtitle.length() >= 2) {
                for (int i = 0; i < last; i++) {
                    if (tail.sameTitle(from[i])) return -1;
                }
                return bestTitle;
            }
        }
        int best = -1, high = 0;
        for (int i = 0; i < in.length; i++) {
            int score = tail.score(in[i]);
            if (score == 0) continue;
            int left = last - 1, right = i - 1;
            int matches = 0;
            while (left >= 0 && right >= 0 && matches < 4) {
                if (from[left].notice) { left--; continue; }
                if (in[right].notice) { right--; continue; }
                int agreement = from[left--].score(in[right--]);
                if (agreement == 0) break;
                matches++;
                score += agreement;
            }
            // A renamed chapter or a missing chapter number needs context.
            if (matches == 0 && !tail.key.equals(in[i].key)) continue;
            if (score > high) {
                best = i;
                high = score;
            } else if (score == high) {
                best = -1;
            }
        }
        return best;
    }

    private static int titleContext(Name[] local, int left, Name[] remote, int right) {
        int matches = 0;
        while (left > 0 && right > 0 && matches < 4) {
            if (local[left - 1].notice) { left--; continue; }
            if (remote[right - 1].notice) { right--; continue; }
            if (!local[--left].sameTitle(remote[--right])) break;
            matches++;
        }
        return matches;
    }

    private static final class Name {
        final int number, volume, part;
        final String key, subtitle;
        final boolean notice;

        Name(String value) {
            String text = title(value).toLowerCase(Locale.ROOT).replaceFirst("^正文\\s*", "");
            Matcher vol = VOLUME.matcher(text);
            volume = vol.find() ? parseNumber(vol.group(1)) : 0;
            if (volume > 0) text = text.substring(vol.end()).trim();
            Matcher match = NUMBER.matcher(text);
            if (match.find()) {
                number = parseNumber(match.group(1) != null ? match.group(1)
                        : match.group(2) != null ? match.group(2) : match.group(3));
                text = text.substring(match.end());
            } else {
                number = 0;
            }
            text = SUFFIX.matcher(text.replaceAll("\\s+", "")).replaceFirst("");
            notice = number == 0 && NOTICE.matcher(text).matches();
            Matcher split = PART.matcher(text);
            part = split.find() ? "上中下".indexOf(split.group(1)) + 1 : 0;
            subtitle = SYMBOLS.matcher(part > 0 ? text.substring(0, split.start()) : text).replaceAll("");
            key = (volume > 0 ? "v" + volume + ":" : "") + (number > 0 ? number + ":" : "")
                    + subtitle + (part > 0 ? "/" + part : "");
        }

        boolean hasTitle() {
            return !notice && !subtitle.isEmpty()
                    && !subtitle.matches("[0-9]+|无题|未命名|正文|番外|序章|后记|大结局|完结");
        }

        boolean sameTitle(Name other) {
            return part == other.part && subtitle.equals(other.subtitle) && hasTitle() && !other.notice;
        }

        int score(Name other) {
            if (notice || other.notice || part != other.part) return 0;
            if (volume > 0 && other.volume > 0 && volume != other.volume) return 0;
            if (key.equals(other.key)) return 5;
            if (number > 0 && other.number > 0) {
                if (number != other.number) return 0;
                return subtitle.equals(other.subtitle) ? 4 : 1;
            }
            return subtitle.length() >= 2 && subtitle.equals(other.subtitle) ? 3 : 0;
        }

        boolean nextPart(Name other) {
            return part != 0 && other.part > part && subtitle.equals(other.subtitle);
        }
    }

    private static int parseNumber(String text) {
        if (text.length() > 10) return 0;
        int total = 0, section = 0, digit = 0;
        for (char c : text.replace('〇', '零').replace('两', '二').toCharArray()) {
            int value = Character.isDigit(c) ? c - '0' : "零一二三四五六七八九".indexOf(c);
            if (value >= 0) {
                digit = digit * 10 + value;
            } else if (c == '万') {
                total = (section + digit) * 10000;
                section = digit = 0;
            } else {
                int unit = c == '千' ? 1000 : c == '百' ? 100 : 10;
                section += Math.max(1, digit) * unit;
                digit = 0;
            }
        }
        return total + section + digit;
    }
}
