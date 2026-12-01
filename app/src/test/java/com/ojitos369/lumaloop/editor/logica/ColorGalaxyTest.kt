package com.ojitos369.lumaloop.editor.logica

import org.junit.Assert.*
import org.junit.Test

class ColorGalaxyTest {
    @Test fun identidadDejaPixelesIguales() {
        val p=intArrayOf(0xff123456.toInt(),0xffabcdef.toInt(),0x80102030.toInt())
        val before=p.copyOf();ColorGalaxy.procesarPixeles(p,3,1,FiltroGalaxy.ORIGINAL,1f,TonoGalaxy())
        assertArrayEquals(before,p)
    }
    @Test fun intensidadCeroEsIdentidad() {
        val p=intArrayOf(0xff123456.toInt(),0xffabcdef.toInt());val before=p.copyOf()
        ColorGalaxy.procesarPixeles(p,2,1,FiltroGalaxy.PELICULA_NOIR,0f,TonoGalaxy())
        assertArrayEquals(before,p)
    }
    @Test fun filtrosMonocromosIgualanCanales() {
        for(f in listOf(FiltroGalaxy.MONOTONO,FiltroGalaxy.PELICULA_NOIR)) {
            val p=intArrayOf(0xffd04a21.toInt(),0xff4070c0.toInt())
            ColorGalaxy.procesarPixeles(p,2,1,f,1f,TonoGalaxy())
            for(c in p) { assertEquals(c ushr 16 and 255,c ushr 8 and 255);assertEquals(c ushr 8 and 255,c and 255) }
        }
    }
    @Test fun brilloPositivoElevaMedia() {
        val p=intArrayOf(0xff303030.toInt(),0xff606060.toInt());val before=p.map{it and 255}.average()
        ColorGalaxy.procesarPixeles(p,2,1,FiltroGalaxy.ORIGINAL,1f,TonoGalaxy().con(AjusteTono.BRILLO,100))
        assertTrue(p.map{it and 255}.average()>before)
    }
    @Test fun autoAclaraImagenOscura() {
        val tone=ColorGalaxy.tonoAutomaticoPixeles(IntArray(80){0xff202020.toInt()})
        assertTrue(tone[AjusteTono.BRILLO]>0)
    }
    @Test fun identidadCuboMapeaEntradas() {
        val cube=ColorGalaxy.cuboLutIdentidad(33);val scale=255f/32
        for(r in 0..32 step 4) for(g in 0..32 step 4) for(b in 0..32 step 4) {
            val c=cube[r][g][b]
            assertTrue(kotlin.math.abs((c ushr 16 and 255)-(r*scale).toInt())<=2)
            assertTrue(kotlin.math.abs((c ushr 8 and 255)-(g*scale).toInt())<=2)
            assertTrue(kotlin.math.abs((c and 255)-(b*scale).toInt())<=2)
        }
    }
    @Test fun colorPuntualConservaRojoYGriseaVerde() {
        val p=intArrayOf(0xffff0000.toInt(),0xff00ff00.toInt())
        ColorGalaxy.colorPuntualPixeles(p,0f,30f)
        assertEquals(255,p[0] ushr 16 and 255);assertEquals(0,p[0] ushr 8 and 255);assertEquals(0,p[0] and 255)
        assertEquals(p[1] ushr 16 and 255,p[1] ushr 8 and 255);assertEquals(p[1] ushr 8 and 255,p[1] and 255)
    }
    @Test fun rendimiento1080x1440() {
        val p=IntArray(1080*1440){i->0xff000000.toInt() or ((i*31 and 255) shl 16) or ((i*17 and 255) shl 8) or (i*7 and 255)}
        val start=System.nanoTime();ColorGalaxy.procesarPixeles(p,1080,1440,FiltroGalaxy.PELICULA_AURA,.8f,TonoGalaxy().con(AjusteTono.BALANCE_LUZ,15))
        val ms=(System.nanoTime()-start)/1_000_000
        println("ColorGalaxy 1080x1440: ${ms} ms")
        assertTrue("tiempo=$ms ms",ms<300)
    }
}
