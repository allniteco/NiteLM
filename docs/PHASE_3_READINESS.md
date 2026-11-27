# Phase 3 readiness

The native session and model repository establish the CPU baseline against which future runtime changes can be compared. Preserve a fixed model revision, prompt suite, sampling settings, device thermal conditions and binary build when comparing results.

Priorities are native parser isolation, a sustained workload and power-measurement harness, a second physical-device run, and runtime validation on 16 KB Android. Defer heterogeneous acceleration and multi-runtime routing until results can be compared against this baseline with identical workloads.
