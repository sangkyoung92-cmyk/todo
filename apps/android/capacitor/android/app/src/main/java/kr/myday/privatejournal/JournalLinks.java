package kr.myday.privatejournal;

import java.util.*;

final class JournalLinks {
    static List<String> suggestions(List<Entry> entries) {
        Set<String> result=new LinkedHashSet<>();
        for(Entry e:entries)if(e.kind.equals("녹음")){
            if(!e.tasks.isEmpty())result.addAll(e.tasks);
            else for(String line:e.memo.split("\n"))if(line.startsWith("할 일: ")){
                // Older summaries have no reliable separator between items.
                String task=line.substring(5).trim();
                if(!task.isEmpty()&&task.length()<=500)result.add(task);
            }
        }
        return new ArrayList<>(result);
    }

}
