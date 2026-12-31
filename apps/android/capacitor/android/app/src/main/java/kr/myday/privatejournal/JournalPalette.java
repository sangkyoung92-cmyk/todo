package kr.myday.privatejournal;

import com.sangkyoung.todo.companion.R;

/** Color roles are shared by every screen; appearance and color mood are independent. */
record JournalPalette(int background,int surface,int inset,int ink,int muted,int accent,int onAccent,int border,int danger,int onDanger,int favorite) {
    static final String[] IDS={"forest","paper","lavender"};
    static final String[] NAMES={"숲의 고요","따뜻한 종이","해질녘 라일락"};
    static int index(String id){for(int i=0;i<IDS.length;i++)if(IDS[i].equals(id))return i;return 0;}
    static int nativeTheme(String id,boolean dark){return switch(index(id)){
        case 1 -> dark?R.style.JournalPaperDark:R.style.JournalPaperLight;
        case 2 -> dark?R.style.JournalLavenderDark:R.style.JournalLavenderLight;
        default -> dark?R.style.JournalForestDark:R.style.JournalForestLight;
    };}
    static JournalPalette of(String id,boolean dark){
        return switch(index(id)){
            case 1 -> dark
                ?new JournalPalette(0xff211c18,0xff2c2520,0xff392f28,0xfff5ede2,0xffc0b2a4,0xffdbc09b,0xff38291a,0xff56483c,0xfff0ada4,0xff491c17,0xffddc189)
                :new JournalPalette(0xfff7f2e9,0xfffffcf6,0xffeee5d8,0xff40352b,0xff716252,0xff795b3f,0xffffffff,0xffd9cdbd,0xffa13e3e,0xffffffff,0xff7a5a15);
            case 2 -> dark
                ?new JournalPalette(0xff201d26,0xff2a2632,0xff37313f,0xfff1ebf6,0xffbcb1c8,0xffcbb9dc,0xff34273f,0xff51465f,0xfff0ada4,0xff491c17,0xffddc189)
                :new JournalPalette(0xfff5f1f8,0xfffffbff,0xffebe3f0,0xff3e3449,0xff70627b,0xff735b87,0xffffffff,0xffd7cce1,0xffa13e3e,0xffffffff,0xff7a5a15);
            default -> dark
                ?new JournalPalette(0xff181e1b,0xff222a25,0xff2c382f,0xffedf0e8,0xffacb8ad,0xffaed0ae,0xff1c3426,0xff414f43,0xfff0ada4,0xff491c17,0xffddc189)
                :new JournalPalette(0xfff5f5ef,0xfffdfdf8,0xffe8eee7,0xff28342e,0xff59675e,0xff416853,0xffffffff,0xffd4dcd2,0xffa13e3e,0xffffffff,0xff7a5a15);
        };
    }
}
