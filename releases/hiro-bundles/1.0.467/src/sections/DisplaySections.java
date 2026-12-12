package app.zipper.knot;

import java.util.List;
import app.zipper.knot.KnotConfig.Item;

/** Independent methods merged into each owner. Knot 3.3 joins tabs and header buttons. */
final class DisplaySections {
    static int hiroTabSection(List<Item> items) {
        for (Item item : items) if ("remove_tab_news".equals(item.key)) return item.sectionRes;
        return 0;
    }

    static int hiroHeaderSection(List<Item> items) {
        for (Item item : items) if ("remove_calendar_button".equals(item.key)) return item.sectionRes;
        return 0;
    }

    static void hiroInsert(List<Item> items, Item option) {
        int at = items.size();
        if (option.sectionRes != 0) {
            for (int i = at - 1; i >= 0; i--) {
                Item item = items.get(i);
                if (item.category == option.category && item.sectionRes == option.sectionRes) {
                    at = i + 1;
                    break;
                }
            }
        }
        items.add(at, option);
    }
}
