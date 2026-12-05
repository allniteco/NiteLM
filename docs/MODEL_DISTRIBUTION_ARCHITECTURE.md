# Model distribution architecture

The desktop pipeline acquires immutable Hugging Face GGUFs, checks the bytes and signs a reviewed catalog. R2 staging/publication plans are independent from the app and require operator approval. A model candidate and a signed distributable artifact are separate states.

Android continues to install models through the document picker into SHA-256-addressed private storage. It checks stored shape and file type, loads one model at a time, and admits a load using current memory pressure and thermal state. It recognizes the pinned artifact hashes and labels without treating provenance as a hardware recommendation.

The future Android registry repository needs a trust store, a durable sequence and digest floor, strict HTTPS origin enforcement, range-aware partial transfers, content-length and full-file SHA-256 validation, and atomic promotion through the native import boundary. Catalog revocation and active-model policies must be agreed before enabling the release path. The current manifest does not request Internet access and the Model Store does not display simulated downloads.
