# Matriz de aceptación de la demo

Propuesta del issue #30 para que Producto coordine las comprobaciones con
Frontend, Backend e IA Core. La matriz registra 45 casos para México (MX/MXN).
Todos comienzan pendientes. La preparación documental no acredita la ejecución
de la demo ni certifica cumplimiento legal o de accesibilidad.

## Archivos

- [Matriz](matrix.csv) contiene pasos, resultado esperado, evidencia solicitada,
  alternativa, responsables por área, dependencias y decisión de cada caso.
- [Registro de sesión](session-template.md) guarda versiones, evidencias y decisiones.
- [Recorrido](demo-runbook.md) organiza la sesión y explica las comprobaciones.
- [Revisión inicial](initial-review.md) distingue los hallazgos documentales de
  las verificaciones operativas pendientes.
- `test-data/validate-demo-acceptance.py` comprueba el registro y admite
  `--matrix` para validar una copia de trabajo.
- `test-data/test_demo_acceptance.py` prueba las reglas del validador con
  matrices temporales.

## Cómo registrar una ejecución

1. Usar un entorno de prueba aislado y acordar responsables. Confirmar primero
   país, credenciales de prueba, datos y tarifa con los equipos.
2. En matrix.csv actualizar status con PENDING, PASS, FAIL, BLOCKED o
   NOT_APPLICABLE. En evidence_ref colocar una ruta o enlace a evidencia redactada.
3. Para cada defecto registrar defect_issue como enlace al issue o #número.
   En decision indicar CONTINUE, BLOCK o NOT_APPLICABLE según la decisión del equipo.
   Registrar el motivo en decision_note, responsable en reviewed_by y fecha ISO
   en reviewed_at. Mantener PENDING si aún no hay decisión.
4. PASS requiere evidencia y decisión CONTINUE. FAIL o BLOCKED requieren issue
   y decisión explícita. NOT_APPLICABLE requiere justificación y revisión.
   Un caso BLOCKER fallido impide la aceptación. Una alternativa para un caso
   REVIEW necesita decisión explícita y issue asociado.
5. Ejecutar desde la raíz del repositorio

       python test-data/validate-demo-acceptance.py
       python test-data/validate-demo-acceptance.py --gate

El primer comando comprueba formato y coherencia de registros. El segundo
falla si quedan pendientes o bloqueantes. El resultado del script no reemplaza
la decisión humana ni verifica por sí mismo las evidencias enlazadas.
El umbral final y cualquier excepción deben acordarse con Producto y los líderes.
Las prioridades BLOCKER y REVIEW son una propuesta de Producto. Si el equipo
acuerda cambiarlas, actualizar la matriz, el validador y sus pruebas juntos.

## Comprobaciones locales

Desde la raíz del repositorio, con Python 3.12 o superior

```powershell
python test-data/validate-demo-acceptance.py
python -m unittest discover -s test-data -p test_demo_acceptance.py -v
python test-data/validate-demo-acceptance.py --gate
```

La matriz inicial contiene 45 casos pendientes. El primer comando y las pruebas
deben pasar. `--gate` debe devolver un código distinto de cero mientras falten
decisiones o existan bloqueos. Es una comprobación del registro, cuya evidencia
debe verificar una persona.

Para trabajar sobre una sesión sin sobrescribir la matriz original, copiar el
CSV a una ruta local y ejecutar

```powershell
python test-data/validate-demo-acceptance.py --matrix ruta/a/matrix.csv
```

## Referencias

- [Issue #30](https://github.com/No-Country-simulation/s-1226-equipo-22/issues/30)
- [Architecture en develop](https://github.com/No-Country-simulation/s-1226-equipo-22/blob/develop/ARCHITECTURE.md)
- [Contribución](https://github.com/No-Country-simulation/s-1226-equipo-22/blob/develop/CONTRIBUTING.md)
- [Datos ambientales](../environmental-factors-2026.1.md)
- [Ejemplos de cálculo](../calculation-examples.md)
- [Límites y datos faltantes](../missing-data.md)

No almacenar claves, tokens, direcciones personales, datos de tarjeta ni
mensajes privados en la matriz o sus evidencias. Usar identidades de prueba.
