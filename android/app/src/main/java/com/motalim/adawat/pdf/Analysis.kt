package com.motalim.adawat.pdf

import kotlin.math.abs

enum class Mode { Word, Sentence, Line, Block }
private val word=Regex("""[\p{L}\p{M}\p{N}_]+(?:[./,:@'’+\-٫٬][\p{L}\p{M}\p{N}_]+)*|[^\s]""")
private val sentence=Regex("""(?s).+?(?:[.!?؟。]+(?=\s|$)|$)""")
fun Mode.range(text:String,index:Int):IntRange {
    if(this==Mode.Line || this==Mode.Block)return text.indices
    return (if(this==Mode.Word)word else sentence).findAll(text)
        .firstOrNull { index in it.range }?.range ?: text.indices
}
fun List<Span>.lines():List<List<Span>>{
    val rows=mutableListOf<MutableList<Span>>()
    for(span in sortedWith(compareBy({it.page},{it.baseline}))){
        val anchor=rows.lastOrNull()?.firstOrNull()
        if(anchor==null || anchor.page!=span.page ||
            abs(anchor.baseline-span.baseline)>maxOf(1f,minOf(anchor.style.size,span.style.size)*.2f))
            rows.add(mutableListOf())
        rows.last().add(span)
    }
    return rows.flatMap { row->
        val columns=mutableListOf<MutableList<Span>>()
        for(run in row.sortedBy {it.bounds.x}){
            val previous=columns.lastOrNull()?.lastOrNull()
            if(previous==null || run.bounds.x-previous.bounds.right>2*maxOf(previous.style.size,run.style.size))
                columns.add(mutableListOf())
            columns.last().add(run)
        }
        columns.onEach { group->
            if(group.count {it.style.rtl}>group.size/2){
                group.reverse()
                var i=0
                while(i<group.size){
                    if(group[i].style.rtl){i++;continue}
                    val start=i
                    while(i<group.size && !group[i].style.rtl)i++
                    group.subList(start,i).reverse()
                }
            }
        }
    }
}
data class Match(val page:Int,val before:String,val after:Change)
fun Book.matches(spans:List<Span>,query:String,replacement:String):List<Match>{
    if(query.isEmpty())return emptyList()
    return spans.mapNotNull {
        val c=pages[it.page].edits[it.id] ?: Change(it)
        val result=c.substitute(query,replacement)
        if(result.value==c.value)null else Match(it.page,c.value,result)
    }
}
fun Book.replace(matches:List<Match>):Book {
    val groups=matches.groupBy { it.page }
    return copy(pages=pages.map { pg->groups[pg.index].orEmpty().fold(pg){ acc,m->acc.withEdit(m.after) } })
}
fun Page.redact(span:Span,black:Boolean):Page {
    val cover=if(black)listOf(Mark(Tool.Text,span.bounds,style=Style(fill=0xff000000.toInt()),rotation=span.rotation)) else emptyList()
    return withEdit(Change(span,"")).copy(marks=marks+cover,redacted=true)
}
fun Book.warnings(available:(Style)->Boolean):Set<String> = buildSet {
    for(p in pages){
        val text=p.marks+p.edits.values.filterNot {it.compatible()}.map {it.mark()}
        for(m in text.filter {it.value.isNotEmpty()}){
            for(face in m.parts.map {it.style}.ifEmpty {listOf(m.style)})if(!available(face))add(face.family+" face missing · using system fallback")
            if(m.value.hasArabic() && !available(m.style))add("Arabic uses an embedded Unicode layer with system glyph outlines.")
            if(m.value.any {it.code>255 && !it.isArabic()})add("Other fallback outlines may not be searchable.")
        }
        if(p.redacted)add("Flatten removes searchable text from redacted pages. Document metadata is not sanitized.")
    }
}

internal fun diagnosis(shows:Int,images:Int,paths:Int)=when {
    shows>0->"Unsupported PDF text encoding or transform"
    paths>=24->"Vector-outlined text"
    images>0->"Image-only scan"
    else->"No text objects"
}

internal fun String.decodedRun(searchable:Boolean,ascending:Boolean):String {
    val presentation=any {it in '\uFB50'..'\uFDFF' || it in '\uFE70'..'\uFEFC'}
    val raw=if((searchable || presentation && ascending) && rightToLeft())reversed() else this
    return if(presentation)java.text.Normalizer.normalize(raw,java.text.Normalizer.Form.NFKC) else raw
}

// Word marks visual-order text with /TagSuspect /Ordering. Reverse the
// glyph clusters, preserving multi-letter ToUnicode mappings and LTR islands.
internal fun logicalArabic(clusters:List<String>):String {
    val logical=clusters.reversed().toMutableList()
    var start=0
    while(start<logical.size){
        if(logical[start].hasArabic() || logical[start].isBlank()){start++;continue}
        var end=start+1
        while(end<logical.size && !logical[end].hasArabic() && logical[end].isNotBlank())end++
        logical.subList(start,end).reverse()
        start=end
    }
    return logical.joinToString("").decodedRun(false,false)
}
