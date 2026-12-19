package com.motalim.adawat.pdf

// UTF-16 offsets match Compose's selection model. Empty parts mean a uniform style.
data class Part(val start:Int,val end:Int,val style:Style)

fun Change.at(index:Int):Style {
    val pos=index.coerceIn(0,maxOf(0,value.lastIndex))
    return (parts.firstOrNull {pos in it.start until it.end}?.style ?: style)
        .copy(align=style.align,rtl=style.rtl)
}

private fun Change.pack(text:String,base:Style,ranges:List<Part>):Change {
    val merged=mutableListOf<Part>()
    for(r in ranges){
        if(r.end<=r.start)continue
        val current=r.copy(style=r.style.copy(align=base.align,rtl=base.rtl))
        val prior=merged.lastOrNull()
        if(prior!=null && prior.style==current.style)merged[merged.lastIndex]=prior.copy(end=r.end)
        else merged+=current
    }
    return if(merged.size<=1)copy(value=text,style=merged.firstOrNull()?.style ?: base,parts=emptyList())
        else copy(value=text,style=base,parts=merged)
}

fun Change.ranges()=parts.ifEmpty {listOf(Part(0,value.length,style))}
fun Change.formatRange(start:Int,end:Int,next:Style):Change {
    val old=at(start)
    val base=style.copy(align=next.align,rtl=next.rtl)
    val a=if(start==end)0 else start
    val b=if(start==end)value.length else end
    fun adjust(s:Style)=s.copy(
        family=if(old.family!=next.family)next.family else s.family,
        size=if(old.size!=next.size)next.size else s.size,
        bold=if(old.bold!=next.bold)next.bold else s.bold,
        italic=if(old.italic!=next.italic)next.italic else s.italic,
        underline=if(old.underline!=next.underline)next.underline else s.underline,
        ink=if(old.ink!=next.ink)next.ink else s.ink,
        fill=if(old.fill!=next.fill)next.fill else s.fill)
    if(value.isEmpty())return copy(style=next)
    return pack(value,base,ranges().flatMap { r->
        listOf(r.copy(end=minOf(a,r.end)),Part(maxOf(a,r.start),minOf(b,r.end),adjust(r.style)),
            r.copy(start=maxOf(b,r.start)))
    })
}

fun Change.splice(a:Int,b:Int,insert:String):Change {
    val text=value.replaceRange(a,b,insert)
    val delta=insert.length-(b-a)
    val carry=at(if(a==b && a>0)a-1 else a)
    val ranges=ranges()
    return pack(text,style.direction(text),ranges.map {it.copy(end=minOf(it.end,a))}+
        Part(a,a+insert.length,carry)+ranges.map {it.copy(start=maxOf(b,it.start)+delta,end=it.end+delta)})
}

fun Change.retype(text:String,from:Int,to:Int):Change {
    if(value==text)return this
    val length=text.length-value.length+to-from
    if(length>=0 && text.startsWith(value.substring(0,from)) && text.endsWith(value.substring(to)))
        return splice(from,to,text.substring(from,from+length))
    val a=value.commonPrefixWith(text).length
    val n=value.substring(a).commonSuffixWith(text.substring(a)).length
    return splice(a,value.length-n,text.substring(a,text.length-n))
}

fun Change.substitute(query:String,replacement:String):Change {
    if(query.isEmpty())return this
    val positions=mutableListOf<Int>()
    var pos=value.indexOf(query,ignoreCase=true)
    while(pos>=0){
        positions+=pos
        pos=value.indexOf(query,pos+query.length,true)
    }
    return positions.asReversed().fold(this){c,i->c.splice(i,i+query.length,replacement)}
}
