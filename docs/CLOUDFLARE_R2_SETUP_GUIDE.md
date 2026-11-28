# Cloudflare R2 setup guide

No Cloudflare resources were created. The proposed domain models.allniteco.com has not been validated. After explicit infrastructure approval, use separate R2 Standard buckets for private staging and approved public artifacts. Scope operator credentials to that bucket and use the S3 endpoint and region auto. Configure the custom domain separately and test range responses and monitoring before linking clients. [Cloudflare S3 compatibility](https://developers.cloudflare.com/r2/api/s3/api/)

Generate a dry-run plan using a signed manifest and the exact local artifact. The plan checks the signature, sequence floor, revocation, byte count and SHA-256.

~~~powershell
python -B tools/model-pipeline/pipeline.py r2-plan $manifest $signature --key $publicKey --key-id $keyId --minimum-sequence $floor --action stage --account-id $accountId --bucket nitelm-models-staging --artifact-id $artifactId --file $model
python -B tools/model-pipeline/pipeline.py r2-plan $manifest $signature --key $publicKey --key-id $keyId --minimum-sequence $floor --action publish --approval $approvedTicket --account-id $accountId --bucket nitelm-models --artifact-id $artifactId --file $model
~~~

Execute the returned AWS CLI command as an argument list only after approval and bucket/domain validation. Configure multipart upload in the external AWS CLI. Do not publish a catalog until every referenced object is present and verified. Verify HTTPS and byte range behavior from the distribution domain. Roll back by signing a higher catalog sequence with the previous verified set. Use usage monitoring and budget alerts before public distribution. Keep administrative credentials and signing keys outside Android and Git.
