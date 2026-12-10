package ru.events;

import java.util.ArrayList;
import java.util.List;

public class LootSet {
   public String name = "Набор";
   public boolean one = false;
   public int rolls = 1;
   public double chance = 100.0;
   public List<LootEntry> items = new ArrayList<>();
}
