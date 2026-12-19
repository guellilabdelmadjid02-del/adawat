package com.motalim.adawat.pdf

import kotlin.math.abs

enum class Mode { Word, Sentence, Line }
private val word=Regex("""[\p{L}\p{N}\p{M}]+(?:[.,:/_@+-][\p{L}\p{N}\p{M}]+)*""")
private val sentence=Regex("""(?s).+?(?:[.!?؟。]+(?=\s|$)|$)""")
fun Mode.range(text:String,index:Int):IntRange {
    if(this==Mode.Line)return text.indices
    return (if(this==Mode.Word)word else sentence).findAll(text)
        .firstOrNull { index in it.range }?.range ?: text.indices
}
fun List<Span>.lines():List<List<Span>>{
    val rows=mutableListOf<MutableList<Span>>()
    for(span in sortedBy {it.baseline}){
        val anchor=rows.lastOrNull()?.firstOrNull()
        if(anchor==null || abs(anchor.baseline-span.baseline)>minOf(anchor.style.size,span.style.size)*.3f)
            rows.add(mutableListOf())
        rows.last().add(span)
    }
    return rows.map { row->
        val rtl=row.count {it.style.rtl}>row.size/2
        row.sortedBy { if(rtl)-it.bounds.x else it.bounds.x }
    }
}
data class Match(val page:Int,val before:String,val after:Change)
fun Book.matches(spans:List<Span>,query:String,replacement:String):List<Match>{
    if(query.isEmpty())return emptyList()
    return spans.mapNotNull {
        val c=pages[it.page].edits[it.id] ?: Change(it)
        val value=c.value.replace(query,replacement,ignoreCase=true)
        if(value==c.value)null else Match(it.page,c.value,c.copy(value=value,style=c.style.direction(value)))
    }
}
fun Book.replace(matches:List<Match>):Book {
    val groups=matches.groupBy { it.page }
    return copy(pages=pages.map { pg->groups[pg.index].orEmpty().fold(pg){ acc,m->acc.withEdit(m.after) } })
}
fun Page.redact(span:Span,black:Boolean):Page {
    val cover=if(black)listOf(Mark(Tool.Text,span.bounds,style=Style(fill=0xff000000.toInt()))) else emptyList()
    return withEdit(Change(span,"")).copy(marks=marks+cover,redacted=true)
}
fun Book.warnings(available:(Style)->Boolean):Set<String> = buildSet {
    for(p in pages){
        val text=p.marks+p.edits.values.filterNot {it.compatible()}.map {it.mark()}
        for(m in text.filter {it.value.isNotEmpty()}){
            if(!available(m.style))add(m.style.family+" face missing · using system fallback")
            if(m.style.rtl || m.value.any {it.code>255})add("Arabic or fallback glyphs may export as non-searchable images.")
        }
        if(p.redacted)add("Flatten removes searchable text from redacted pages. Document metadata is not sanitized.")
    }
}
