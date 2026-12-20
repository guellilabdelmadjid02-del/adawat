package com.motalim.adawat.pdf

// OCR boxes often stop at a dark pixel, leaving an antialiased fringe.
// Expand to a clean perimeter, then trim whitespace to measure the ink.
internal fun isolate(box:List<Int>,width:Int,height:Int,pixel:(Int,Int)->Int):ScanWord? {
    var (l,t,r,b)=box
    if(l<2 || t<2 || r>=width-1 || b>=height-1 || r-l<3 || b-t<3)return null
    val colors=mutableMapOf<Int,Int>()
    fun count(c:Int){colors[c]=(colors[c] ?: 0)+1}
    for(x in l-1..r){count(pixel(x,t-1));count(pixel(x,b))}
    for(y in t until b){count(pixel(l-1,y));count(pixel(r,y))}
    val paper=colors.maxBy {it.value}.key
    fun column(x:Int)=(t until b).any {pixel(x,it)!=paper}
    fun row(y:Int)=(l until r).any {pixel(it,y)!=paper}
    repeat(5){
        if(l<1 || t<1 || r>=width || b>=height)return null
        if(column(l-1))l--
        if(column(r))r++
        if(row(t-1))t--
        if(row(b))b++
    }
    if(l<1 || t<1 || r>=width || b>=height || column(l-1) || column(r) || row(t-1) || row(b))return null
    while(l<r && !column(l))l++
    while(r>l && !column(r-1))r--
    while(t<b && !row(t))t++
    while(b>t && !row(b-1))b--
    return if(r-l<3 || b-t<3)null else ScanWord(l,t,r,b,paper)
}

// Build a transient selection. Never erase the space between words, and
// stop at paragraph gaps, columns, style changes or previously edited rows.
internal fun Span.scanSelection(words:List<Span>,mode:Mode,page:Page):Span {
    if(scan==null || mode==Mode.Word || id in page.edits)return this
    val rows=words.filter {it.scan!=null && it.page==this.page}
        .groupBy {it.scan!!.line}.toSortedMap().values.map {it.sortedBy {s->s.bounds.x}}
    val index=rows.indexOfFirst {this in it}
    if(index<0)return this
    fun usable(row:List<Span>)=row.none {it.id in page.edits} &&
        row.zipWithNext().all {(a,b)->b.bounds.x-a.bounds.right<maxOf(a.style.size,b.style.size)*2}
    if(!usable(rows[index]))return this
    fun adjacent(a:List<Span>,b:List<Span>):Boolean {
        if(!usable(a) || !usable(b))return false
        val x=a.sortedBy {it.style.size}[a.size/2]
        val y=b.sortedBy {it.style.size}[b.size/2]
        return x.style.bold==y.style.bold && x.style.ink==y.style.ink &&
            y.style.size/x.style.size in .8f..1.25f &&
            (y.baseline-x.baseline)/x.style.size in .8f..1.8f &&
            minOf(a.last().bounds.right,b.last().bounds.right)>maxOf(a.first().bounds.x,b.first().bounds.x)
    }
    var start=index
    var end=index
    if(mode==Mode.Block){
        while(start>0 && adjacent(rows[start-1],rows[start]))start--
        while(end<rows.lastIndex && adjacent(rows[end],rows[end+1]))end++
    }
    val lines=rows.subList(start,end+1).map {row->
        if(row.count {it.style.rtl}*2>=row.size)row.reversed() else row
    }
    val group=lines.flatten()
    if(group.size<2)return this
    val x=group.minOf {it.bounds.x}
    val y=group.minOf {it.bounds.y}
    val rect=Bounds(x,y,group.maxOf {it.bounds.right}-x,group.maxOf {it.bounds.bottom}-y)
    val value=lines.joinToString("\n"){line->line.joinToString(" "){it.text}}
    val anchor=lines.first().sortedBy {it.style.size}[lines.first().size/2]
    return copy(text=value,bounds=rect,baseline=anchor.baseline,style=anchor.style.direction(value),members=group)
}

internal fun Span.initialChange()=Change(this,wrap=if(members.isNotEmpty() && '\n' in text)bounds.w else null)
