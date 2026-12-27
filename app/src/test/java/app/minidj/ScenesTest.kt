package app.minidj

/* THE SAME BRAIN, THE SAME SCENES: Mini DJ's own tests (test/scenes.js: what a person does and what must sound), inside the JavaScript engine this
   app carries, with its false phone and its false YouTube. What they say there must be true here. */

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScenesTest {
    @Test fun everySceneOfMiniDj() {
        Js("core/youtube.js", "core/brain.js", "test/world.js", "test/phone.js", "test/scenes.js").use { js ->
            js.run("""
                globalThis.out = []; globalThis.over = false;
                const flush = async () => { for (let i = 0; i < 25; i++) await null; };
                const W = DjWorld(flush), check = (c, got, want) => out.push({ c, ok: JSON.stringify(got) === JSON.stringify(want), got: JSON.stringify(got), want: JSON.stringify(want) });
                Date.now = W.clock.now;
                (async () => {
                    for (const [name, f] of DjScenes(W, DjPhone(W, MiniDJBrain), check, { stream: false })) try { await f(); } catch (e) { check(name + ': reached its end', String((e && e.stack) || e), ''); }
                    over = true;
                })(); 0""")
            assertEquals("the scenes reached their end", true, js.run("over"))
            val all = JSONArray(js.run("JSON.stringify(out)") as String); val l = List(all.length()) { all.getJSONObject(it) }
            val bad = l.filter { !it.getBoolean("ok") }
            println("the brain inside QuickJS: ${l.size - bad.size} of ${l.size} right")
            assertTrue(bad.joinToString("\n") { o: JSONObject -> "FAILS ${o.getString("c")}\n  got  ${o.optString("got")}\n  want ${o.optString("want")}" }, bad.isEmpty())
            assertTrue("there are scenes", l.size > 50)
        }
    }
}
