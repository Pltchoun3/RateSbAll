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
    private static volatile int size = 1;

    /** Joueurs dans ta party, toi compris (compté dans les messages ; « /p list » le corrige). */
    public static int size() {
        return size;
    }

    public static void onChat(String raw) {
        for (String line : raw.split("\n")) {
            String l = Tracker.clean(line);
            java.util.regex.Matcher c = COUNT.matcher(l);
            if (c.matches()) size = Integer.parseInt(c.group(1));
            else if (JOIN.matcher(l).matches()) size++;
            else if (LEFT.matcher(l).matches()) size = Math.max(1, size - 1);
            else if (l.startsWith("You have joined ") && l.endsWith(" party!")) size = 2;
            else if (l.startsWith("You'll be partying with: ")) size = 2 + l.split(",").length;
            if (IN.matcher(l).matches()) in = true;
            else if (OUT.matcher(l).matches()) {
                in = false;
                size = 1;
            }
        }
    }

    public static boolean in() {
        return in;
    }
}
