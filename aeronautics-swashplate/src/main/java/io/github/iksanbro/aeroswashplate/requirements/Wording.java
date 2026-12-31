package io.github.iksanbro.aeroswashplate.requirements;

/**
 * Says in words what is wrong with the other mods, where the language files of this mod are not loaded: in the window with which the game stops, and
 * in the log. (The notice before the title screen has its texts from the language files.)
 */
final class Wording {
    private static final String NAME = "Create Aeronautics: Swashplate";

    private Wording() {
    }

    /**
     * No quotes, braces or percent signs: the window takes what it gets for a pattern.
     */
    static String describe(final Requirements.Problem problem, final boolean russian) {
        final OtherMod mod = problem.mod();
        final String title = "§6" + mod.title() + "§r";
        final String installed = title + " " + problem.installed();
        final String install = (russian ? "Установи версию " + mod.from() + " или новее" : "Install version " + mod.from() + " or later")
                + (mod.before() == null ? "" : (russian ? ", но не " : ", but not ") + mod.before()) + ":\n" + mod.page();
        final String installTested = russian ? "Установи " + mod.title() + " " + mod.tested() + " или обнови Swashplate:\n" + mod.page()
                : "Install " + mod.title() + " " + mod.tested() + ", or a later version of Swashplate:\n" + mod.page();
        return switch (problem.kind()) {
            case MISSING -> (russian ? "Моду " + NAME + " нужен мод " + title + ", его нет. " : NAME + " needs the mod " + title + ", which is not there. ") + install;
            case VERSION -> (russian ? "Моду " + NAME + " не подходит " + installed + ". " : NAME + " does not work with " + installed + ". ") + install;
            case CHANGED -> (russian ? "Мод " + installed + " вышел позже, чем " + NAME + ", и устроен иначе. "
                    : installed + " came out later than " + NAME + " and works differently. ") + installTested;
            case PARTLY -> (russian ? "Мод " + installed + " вышел позже, чем " + NAME + ", часть связи может не работать. "
                    : installed + " came out later than " + NAME + ", some of what connects them may not work. ") + installTested;
        };
    }
}
