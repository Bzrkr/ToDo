package com.todomd.sync

import com.todomd.Folder
import com.todomd.Md
import com.todomd.Store
import org.json.JSONArray
import org.json.JSONObject

object SyncPayload {
    fun serialize(store: Store): String {
        val root = JSONObject()
        root.put("version", 1)
        root.put("timestamp", System.currentTimeMillis())
        val arr = JSONArray()
        for (f in Folder.values()) {
            val tasks = store.all(f)
            for (t in tasks) {
                val item = JSONObject()
                item.put("id", t.id)
                item.put("folder", f.name)
                item.put("md", Md.write(t))
                arr.put(item)
            }
        }
        root.put("tasks", arr)
        return root.toString(2)
    }

    fun deserializeAndApply(store: Store, jsonStr: String): Int {
        val root = JSONObject(jsonStr)
        val arr = root.getJSONArray("tasks")
        var count = 0
        for (i in 0 until arr.length()) {
            runCatching {
                val item = arr.getJSONObject(i)
                val id = item.getString("id")
                val folder = runCatching { Folder.valueOf(item.getString("folder")) }.getOrDefault(Folder.PLANNED)
                val md = item.getString("md")
                val task = Md.parse(id, md)
                store.save(task, folder)
                count++
            }
        }
        return count
    }
}
