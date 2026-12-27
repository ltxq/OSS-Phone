package dev.ossphone.mc.input;

//? if <1.21.9 {
/*/^* As the game has it from 1.21.9 on. ^/
public record CharacterEvent(int codepoint) {
   public String codepointAsString() {
      return Character.toString(this.codepoint);
   }
}
*///?}
