# Plan de desarrollo paralelo

El **estado** vive en las issues y en sus dependencias de GitHub. Este documento solo explica el orden.
Rojo: lo hace una persona. Morado: puerta de decisión.

```mermaid
flowchart LR
  classDef humano fill:#e99695,color:#000
  classDef puerta fill:#7057ff,color:#fff
  subgraph M0
    n1["#1 ENV"]:::humano
    n2["#2 LOOK"]:::humano
    n3["#3 MUSIC"]:::humano
    n4["#4 INSTALL"]:::humano
    n5["#5 SDKENV"]:::humano
    n6["#6 G0"]:::puerta
  end
  subgraph M1
    n7["#7 GRADLE"]
    n8["#8 INSPECT"]
    n9["#9 RVIEWS"]
    n10["#10 INSPUI"]
    n11["#11 INSPTEST"]
    n12["#12 POC1"]:::humano
    n13["#13 ANALYZE"]
    n14["#14 EXEC"]
    n15["#15 POC2"]:::humano
    n16["#16 A11Y"]
    n17["#17 G1"]:::puerta
  end
  subgraph M2
    n18["#18 HELLO"]
    n19["#19 KEYS"]
    n20["#20 PROBE"]
    n21["#21 POC3"]:::humano
    n22["#22 POC4A"]:::humano
  end
  subgraph M3
    n23["#23 SDKGET"]
    n24["#24 PINGA"]
    n25["#25 PINGW"]
    n26["#26 FREEZE"]
    n27["#27 POC4"]:::humano
    n28["#28 PLANB"]
    n29["#29 G2"]:::puerta
    n30["#30 CODEC"]
    n31["#31 WPROTO"]
    n32["#32 CONTRACT"]
  end
  subgraph M4
    n33["#33 POC5DEV"]
    n34["#34 POC5"]:::humano
    n35["#35 G3"]:::puerta
    n36["#36 PARSER"]
    n37["#37 SESSION"]
    n38["#38 EXECUTOR"]
    n39["#39 LINK"]
    n40["#40 WUI"]
    n41["#41 WCMD"]
    n42["#42 ONBOARD"]
    n43["#43 SECREV"]
    n44["#44 MVP"]:::humano
  end
  subgraph M5
    n45["#45 PERF"]
    n46["#46 ROBUST"]
    n47["#47 FORMAT"]
  end
  subgraph M6
    n48["#48 VIBRATE"]
    n49["#49 EDIT"]
    n50["#50 CUSTOM"]
    n51["#51 I18N"]
    n52["#52 DEVICES"]
    n53["#53 PUBLIC"]:::humano
  end
  n1 --> n4
  n2 --> n6
  n3 --> n6
  n4 --> n6
  n7 --> n8
  n8 --> n9
  n8 --> n10
  n8 --> n11
  n1 --> n12
  n5 --> n12
  n9 --> n12
  n10 --> n12
  n12 --> n13
  n13 --> n14
  n14 --> n15
  n15 --> n16
  n15 --> n17
  n18 --> n20
  n6 --> n21
  n19 --> n21
  n20 --> n21
  n6 --> n22
  n7 --> n24
  n23 --> n24
  n22 --> n24
  n18 --> n25
  n19 --> n25
  n22 --> n25
  n13 --> n26
  n22 --> n26
  n21 --> n27
  n24 --> n27
  n25 --> n27
  n6 --> n28
  n7 --> n28
  n27 --> n29
  n26 --> n29
  n26 --> n30
  n26 --> n31
  n18 --> n31
  n30 --> n32
  n31 --> n32
  n17 --> n33
  n29 --> n33
  n30 --> n33
  n31 --> n33
  n33 --> n34
  n34 --> n35
  n35 --> n36
  n35 --> n37
  n37 --> n38
  n36 --> n38
  n35 --> n39
  n35 --> n40
  n40 --> n41
  n35 --> n42
  n38 --> n43
  n39 --> n43
  n41 --> n43
  n42 --> n43
  n43 --> n44
  n44 --> n45
  n44 --> n46
  n44 --> n47
  n44 --> n48
  n44 --> n49
  n44 --> n50
  n44 --> n51
  n44 --> n52
  n44 --> n53
```

## Oleadas

Nadie empieza hasta que la persona propietaria autorice la fase de implementación.

| Oleada | En paralelo | Se abre con |
| --- | --- | --- |
| 0 (persona) | #1, #2, #3, #5 y después #4 | Ya |
| 1 (agentes) | #7 Android · #18 pulsera · #19 y #23 scripts | Autorización |
| 2 | #8 y luego #9, #10, #11 · #20 pulsera | #7, #18 |
| 3 (persona) | #12 Hevy · #22 canal oficial · #21 pulsera | Oleada 2 y #6 |
| 4 | #13 → #14 → #15 → #17 · #24 y #25 · #26 | Resultados reales |
| 5 | #27 · #30 y #31 → #32 | #26 |
| 6 | #17 y #29 → #33 → #34 → #35 | Puertas |
| 7 (MVP) | Android #36, #37, #39, #42 · pulsera #40 → #41 · #38 | #35 |

## Archivos compartidos

- #7 y #18 tocan `.github/workflows/`: cada una crea **su propio archivo** (`android.yml`, `wearable.yml`).
- #19 y #23 tocan `tools/README.md`: solo añaden una fila; la segunda en fusionarse resuelve el conflicto.
- #9, #11 e #10: archivos distintos. Si coinciden, se hacen en ese orden.
- #36 y #38 comparten `hevy-source`: en serie.
- #42 y #39 comparten `android/app`: #42 solo toca la pantalla.

## Camino crítico

#1 → #4 → #6 → #22 decide el canal. #7 → #8 → #12 → #13 → #14 → #15 decide Hevy. Si #22 falla se activa #28; si #15 falla, #16.

## Contingencias

#16 y #28 llevan `blocked` y **no** se asignan salvo que su puerta lo pida. #49 es solo investigación.
