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
