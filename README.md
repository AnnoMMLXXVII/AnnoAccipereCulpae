# AnnoAccipereCulpae
Finance of All things

## Local API sandbox

Try the API with no Postgres or Docker. This uses an in-memory database with the
bundled sample data and a Swagger UI for sending JSON. It listens on 127.0.0.1 only.

```bash
cd acceipere-culpae-api
./mvnw -Psandbox -DbuildVersion=dev spring-boot:run -Dspring-boot.run.profiles=sandbox
```

- Swagger UI: http://localhost:8080/swagger-ui.html. Pick an endpoint, click **Try it out**, edit the JSON and click **Execute**.
- Bruno: open the `bruno/` folder as a collection and pick the **Sandbox** environment.
- Start empty instead of with sample data: `SANDBOX_SEED=false ./mvnw ...`
- Data is wiped when the app stops. H2 and Swagger are only in the `sandbox` Maven profile, so they never ship in the normal build.

Request body for one expense (Amount is always computed by the server):

```json
{ "date": "12/20/2026", "description": "WF Water", "quantity": 3, "price": 4.99, "source": "Chase", "category": "Grocery" }
```
