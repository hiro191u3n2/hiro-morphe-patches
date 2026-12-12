package app.zipper.knot;

import app.zipper.knot.KnotConfig.Item;
import static app.zipper.knot.KnotConfig.Category.*;
import java.util.*;

public final class SectionsCheck {
    static Item row(String key, int section) { return new Item(key,DISPLAY,section); }
    static void check(int tabs, int header, int[] choices, int mask) {
        List<Item> list=new ArrayList<>();
        list.add(row("remove_tab_news",tabs));
        list.add(row("remove_tab_mini",tabs));
        list.add(row("remove_calendar_button",header));
        list.add(row("remove_album_button",header));
        list.add(row("theme",20));
        list.add(new Item("notification",NOTIFICATION,header));
        List<Item> added=new ArrayList<>();
        for(int choice:choices) {
            if((mask & (1<<choice))==0)continue;
            int count=choice==0?2:choice==1?4:1;
            for(int i=0;i<count;i++){
                int section=choice==0?DisplaySections.hiroTabSection(list):DisplaySections.hiroHeaderSection(list);
                assert section==(choice==0?tabs:header);
                Item row=row("test_"+choice+"_"+i,section);
                DisplaySections.hiroInsert(list,row);
                added.add(row);
            }
        }
        assert list.size()==6+added.size();
        assert list.get(list.size()-2).key.equals("theme");
        assert list.get(list.size()-1).key.equals("notification");
        for(Item option:added) assert Collections.frequency(list,option)==1;
        Set<Integer> headers=new HashSet<>();
        int prev=-1;
        for(Item item:list) if(item.category==DISPLAY && prev!=item.sectionRes){
            assert headers.add(item.sectionRes);
            prev=item.sectionRes;
        }
    }

    public static void main(String[] args) {
        int count=0;
        for(int[] order:new int[][]{{0,1,2},{0,2,1},{1,0,2},{1,2,0},{2,0,1},{2,1,0}})
            for(int mask=0;mask<8;mask++)
                for(int header:new int[]{10,11}) {check(10,header,order,mask);count++;}
        List<Item> none=new ArrayList<>();
        assert DisplaySections.hiroTabSection(none)==0 && DisplaySections.hiroHeaderSection(none)==0;
        DisplaySections.hiroInsert(none,row("fallback",0));
        assert none.size()==1;
        System.out.println(count+" display grouping cases and missing anchor fallback verified");
    }
}
