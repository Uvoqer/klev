// Read Android ART v3 dual clock and hprof-conv output with 32-bit IDs.
const fs = require('node:fs')

function trace(b) {
    const base = b.indexOf('SLOW')
    const header = b.toString('utf8', 0, base)
    if (!header.includes('clock=dual') || base < 0 || b.readUInt16LE(base+4) !== 3) throw Error('Expected ART v3 dual')
    const thread = Number(header.match(/^(\d+)\tmain$/m)[1])
    const methods = new Map()
    for (const line of header.split('\n')) {
        const [id, name, method] = line.split('\t')
        if (name?.startsWith('ru.klev.')) methods.set(Number(id), name.split('.').pop()+'.'+method)
    }
    const step = b.readUInt16LE(base+16)
    const start = new Map()
    const result = []
    for (let i=base+b.readUInt16LE(base+6); i+step<=b.length; i+=step) {
        if (b.readUInt16LE(i)!==thread) continue
        const word = b.readUInt32LE(i+2)
        const name = methods.get(word & ~3)
        if (!name) continue
        const cpu = b.readUInt32LE(i+6), wall = b.readUInt32LE(i+10)
        if ((word&3)===0) start.set(name,{cpu,wall})
        else if (start.has(name)) {
            const prev = start.get(name)
            if (wall-prev.wall>5000) result.push({name, startMs:prev.wall/1000, wallMs:(wall-prev.wall)/1000, cpuMs:(cpu-prev.cpu)/1000})
            start.delete(name)
        }
    }
    return result.sort((a,b)=>b.wallMs-a.wallMs).slice(0,8)
}

function heap(b) {
    const u = i => b.readUInt32BE(i)
    let i = b.indexOf(0)+1
    if (u(i)!==4) throw Error('Expected 4-byte ID')
    i += 12
    const names = new Map(), classes = new Map(), counts = new Map()
    const sizes = [0,0,4,0,1,2,4,8,1,2,4,8]
    while (i<b.length) {
        const type = b[i], len = u(i+5)
        i += 9
        const end = i+len
        if (type===1) names.set(u(i), b.toString('utf8',i+4,end))
        if (type===2) classes.set(u(i+4), u(i+12))
        if (type===12 || type===28) while (i<end) {
            const tag = b[i++]
            if (tag===32) {
                i += 36
                let n = b.readUInt16BE(i)
                i += 2
                while(n--) i += 3+sizes[b[i+2]]
                n = b.readUInt16BE(i)
                i += 2
                while(n--) i += 5+sizes[b[i+4]]
                i += 2+5*b.readUInt16BE(i)
            } else if (tag===33) {
                const cls = u(i+8)
                counts.set(cls, (counts.get(cls)||0)+1)
                i += 16+u(i+12)
            } else if (tag===34) i += 16+4*u(i+8)
            else if (tag===35) i += 13+sizes[b[i+12]]*u(i+8)
            else if (tag===255 || tag===5 || tag===7) i += 4
            else if (tag===1 || tag===4 || tag===6) i += 8
            else if (tag===2 || tag===3 || tag===8) i += 12
            else throw Error('Unknown heap tag '+tag+' at '+i)
        }
        if (i>end) throw Error('Invalid segment')
        i = end
    }
    const result = {}
    for (const [id,n] of counts) {
        const cls = names.get(classes.get(id))
        if (cls && /MainActivity$|^android[./]app[./]Activity$/.test(cls)) result[cls] = n
    }
    return result
}

for (const name of process.argv.slice(2)) {
    const rows = trace(fs.readFileSync(name+'.trace'))
    const counts = heap(fs.readFileSync(name+'.std.hprof'))
    const title = name.endsWith('before') ? 'До исправления' : 'После исправления'
    fs.writeFileSync(name+'.html', '<!doctype html><meta charset="utf-8"><style>body{background:#0a1718;color:#f2f6f1;margin:38px 55px;font:18px Segoe UI}h2{font-size:30px;margin:6px 0 20px}b,th{color:#81e3c2}table{width:100%;border-collapse:collapse;font:17px Consolas}td,th{padding:10px;text-align:right;border-bottom:1px solid #264642}td:first-child,th:first-child{text-align:left}td:last-child{color:#ffa369}p{color:#b4c9c4}div{background:#152829;padding:22px;margin-top:24px}</style><b>КЛЁВ &nbsp; / &nbsp; Android 9 · x86_64 &nbsp; / &nbsp; '+name.split('/').pop()+'.trace</b><h2>'+title+'</h2><p>ART · главный поток · шаг 2 мс · самые длинные вызовы приложения</p><table><tr><th>Метод</th><th>Начало, мс</th><th>Время, мс</th><th>CPU, мс</th></tr>'+
        rows.map(r=>'<tr><td>'+r.name.replaceAll('<','&lt;')+'</td><td>'+r.startMs+'</td><td>'+r.wallMs+'</td><td>'+r.cpuMs+'</td></tr>').join('')+
        '</table><div><b>HPROF &nbsp; / &nbsp; После четырёх поворотов и GC</b><p>ru.klev.diary.MainActivity &nbsp; · &nbsp; экземпляров в куче &nbsp; <strong>'+counts['ru.klev.diary.MainActivity']+'</strong></p></div>')
    console.log(name)
    console.table(rows)
    console.table(counts)
}
