package dev.gamadive;

import com.google.gson.*;
import java.util.*;

public final class Action {
    public final String op, text;
    public final int x,y,x2,y2,amount;
    public final String preview;
    private static final Map<String,String> fields=Map.of(
        "click","x y","move","x y","drag","x y x2 y2","scroll","x y amount",
        "type","text","key","text","mark","x y","openChrome","","shortcut","text");
    static final Set<String> keys=Set.of("ENTER","TAB","ESCAPE","LEFT","RIGHT","UP","DOWN","BACK_SPACE");
    static int integer(JsonObject obj,String name,int low,int high) {
        if (!obj.has(name)) return 0;
        JsonPrimitive p=obj.getAsJsonPrimitive(name);
        if (!p.isNumber() || !p.getAsString().matches("-?[0-9]{1,4}")) throw new IllegalArgumentException();
        int n=p.getAsInt();
        if(n<low || n>high) throw new IllegalArgumentException();
        return n;
    }
    public Action(JsonObject args) {
        if(!args.getAsJsonPrimitive("op").isString())throw new IllegalArgumentException();
        op=args.get("op").getAsString();
        if (!fields.containsKey(op) || !args.keySet().equals(Set.of(("op "+fields.get(op)).trim().split(" ")))) throw new IllegalArgumentException();
        x=integer(args,"x",0,1000); y=integer(args,"y",0,1000);
        x2=integer(args,"x2",0,1000); y2=integer(args,"y2",0,1000);
        amount=integer(args,"amount",-5,5);
        if(op.equals("scroll") && amount==0) throw new IllegalArgumentException();
        if(args.has("text") && !args.getAsJsonPrimitive("text").isString()) throw new IllegalArgumentException();
        text=args.has("text")?args.get("text").getAsString():"";
        if(text.length()>160 || text.matches("(?s).*[\\p{Cc}\\p{Cf}\\p{Zl}\\p{Zp}].*") ||
           (args.has("text") && text.trim().isEmpty()) || (op.equals("key")&&!keys.contains(text))) throw new IllegalArgumentException();
        if(op.equals("shortcut")&&!Set.of("CTRL_L","CTRL_T","CTRL_SHIFT_M","CTRL_F").contains(text))throw new IllegalArgumentException();
        preview=op.equals("openChrome")?"Open Google Chrome":op+(text.isEmpty()?" at "+x+", "+y+(op.equals("drag")?" to "+x2+", "+y2:op.equals("scroll")?" by "+amount:""):"  “"+text+"”");
    }
    public static int pixel(int n,int start,int extent) {
        if(n<0 || n>1000 || extent<=0) throw new IllegalArgumentException();
        return start+(int)Math.round(n*(extent-1)/1000.0);
    }
    static JsonObject declaration(){
        JsonObject props=new JsonObject();
        for(String k:"x y x2 y2 amount".split(" ")) props.add(k,Live.obj("type","INTEGER"));
        props.add("op",Live.obj("type","STRING","enum",fields.keySet()));
        props.add("text",Live.obj("type","STRING"));
        return Live.obj("name","act","description","One action on last screen. Coordinates 0..1000 from top left. click/move/mark: x,y. drag: x,y,x2,y2. scroll: x,y,amount (-5..5 positive down). type: text. key: text one of "+keys+". Windows only: openChrome with no arguments, shortcut with text CTRL_L, CTRL_T, CTRL_SHIFT_M or CTRL_F. Omit unused arguments.",
            "parameters",Live.obj("type","OBJECT","properties",props,"required",List.of("op")));
    }
}
