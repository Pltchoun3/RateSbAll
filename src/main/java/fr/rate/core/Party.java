package fr.rate.core;

import java.util.regex.Pattern;

/** Es-tu dans une party ? Lu dans les messages du chat. */
public final class Party {
    private Party() {}

    private static final Pattern IN = Pattern.compile("^(?:You have joined .+ party!|(?:\\[[^\\]]+\\] )?\\w{1,16} joined the party\\.|You'll be partying with: .+"
            + "|Party Members \\(\\d+\\)|Party Leader: .+|Party Finder > .+ joined the (?:dungeon )?group!.*|Party > .+: .*|Party Leader, .+, summoned you to their server\\.)$");
    private static final Pattern OUT = Pattern.compile("^(?:You left the party\\.|.+ has disbanded the party!|The party was disbanded.*"
            + "|You have been kicked from the party.*|You are not (?:currently )?in a party.*)$");

    private static final Pattern JOIN = Pattern.compile("^(?:\\[[^\\]]+\\] )?\\w{1,16} joined the party\\.$");
    private static final Pattern LEFT = Pattern.compile("^(?:(?:\\[[^\\]]+\\] )?\\w{1,16} (?:has left the party\\.|has been removed from the party\\.|was removed from your party because they disconnected\\.?)|Kicked .+ because they were offline\\.)$");
    private static final Pattern COUNT = Pattern.compile("^Party Members \\((\\d+)\\)$");

    private static volatile boolean in;
    /** Membres connus (messages du chat et « /p list »), sans toi. */
    private static final java.util.Set<String> MEMBERS = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private static final Pattern TALK = Pattern.compile("^Party > (?:[^\\w\\[]+ ?)?(?:\\[[^\\]]+\\] )?(\\w{1,16})[^:]*: ");
    private static final Pattern LISTED = Pattern.compile("^(?:Party Leader|Party Moderators|Party Members|You'll be partying with): (.+)$");
    private static final Pattern CAME = Pattern.compile("^(?:You have joined )?(?:\\[[^\\]]+\\] )?(\\w{1,16})(?: joined the party\\.|'s party!)$");
    private static final Pattern GONE = Pattern.compile("^(?:Kicked )?(?:\\[[^\\]]+\\] )?(\\w{1,16}) (?:has left|has been removed|was removed|because they were).*");

    public static boolean member(String name) {
        return name != null && MEMBERS.contains(name.toLowerCase(java.util.Locale.ROOT));
    }

    private static void names(String l) {
        java.util.regex.Matcher m = TALK.matcher(l);
        if (m.find()) MEMBERS.add(m.group(1).toLowerCase(java.util.Locale.ROOT));
        else if ((m = LISTED.matcher(l)).matches()) {
            for (String w : m.group(1).replaceAll("\\[[^\\]]*\\]", " ").split("[^\\w]+")) if (w.length() > 1) MEMBERS.add(w.toLowerCase(java.util.Locale.ROOT));
        } else if ((m = CAME.matcher(l)).matches()) MEMBERS.add(m.group(1).toLowerCase(java.util.Locale.ROOT));
        else if ((m = GONE.matcher(l)).matches()) MEMBERS.remove(m.group(1).toLowerCase(java.util.Locale.ROOT));
    }
    private static volatile int size = 1;

    /** Joueurs dans ta party, toi compris (compté dans les messages ; « /p list » le corrige). */
    public static int size() {
        return size;
    }

    public static void onChat(String raw) {
        for (String line : raw.split("\n")) {
            String l = Tracker.clean(line);
            names(l);
            java.util.regex.Matcher c = COUNT.matcher(l);
            if (c.matches()) size = Integer.parseInt(c.group(1));
            else if (JOIN.matcher(l).matches()) size++;
            else if (LEFT.matcher(l).matches()) size = Math.max(1, size - 1);
            else if (l.startsWith("You have joined ") && l.endsWith(" party!")) size = 2;
            else if (l.startsWith("You'll be partying with: ")) size = 2 + l.split(",").length;
            if (IN.matcher(l).matches()) in = true;
            else if (OUT.matcher(l).matches()) {
                in = false;
                MEMBERS.clear();
                size = 1;
            }
        }
    }

    public static boolean in() {
        return in;
    }
}
