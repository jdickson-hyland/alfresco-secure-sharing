# Secure Document Sharing API

The `alfresco-secure-sharing-platform` module exposes a REST API for generating and resolving tokenised, expiring share links for Alfresco content nodes.

## Features

- Configurable expiry (days and/or hours)
- **Public** links — accessible by anyone with the URL
- **Secure** links — restricted to named email addresses, protected by a generated one-time password
- Optional **one-time use** — link becomes inaccessible after the first successful access
- Automatic email delivery via Alfresco's mail service (link email + separate password email)

---

## Endpoints

### 1. Create a Share Link

**`POST /alfresco/service/api/secure-sharing/share-links`**

Requires Alfresco user authentication.

#### Request

```http
POST /alfresco/service/api/secure-sharing/share-links
Content-Type: application/json
Authorization: Basic <base64(user:password)>
```

```json
{
  "nodeRef":     "workspace://SpacesStore/3f8e2b1a-...",
  "expiryDays":  7,
  "expiryHours": 0,
  "accessType":  "SECURE",
  "oneTimeUse":  true,
  "allowedEmails": [
    "alice@example.com",
    "bob@example.com"
  ]
}
```

| Field | Type | Required | Description |
|---|---|---|---|
| `nodeRef` | string | Yes | Alfresco NodeRef of the document to share |
| `expiryDays` | int | No (default 0) | Number of days until the link expires |
| `expiryHours` | int | No (default 0) | Additional hours (combined with `expiryDays`; total must be > 0) |
| `accessType` | string | No (default `PUBLIC`) | `PUBLIC` or `SECURE` |
| `oneTimeUse` | boolean | No (default false) | If true, link is invalidated after first access |
| `allowedEmails` | string[] | Required for `SECURE` | Email addresses authorised to access the link |

#### Response — 201 Created

```json
{
  "token":        "f47ac10b-58cc-4372-a567-0e02b2c3d479",
  "shareUrl":     "http://your-server/alfresco/service/api/secure-sharing/share-links/f47ac10b-...",
  "nodeRef":      "workspace://SpacesStore/3f8e2b1a-...",
  "documentName": "contract.pdf",
  "accessType":   "SECURE",
  "oneTimeUse":   true,
  "expiryDate":   "2026-05-27T12:00:00.000+0000"
}
```

For `SECURE` links, each address in `allowedEmails` receives two emails automatically:
1. An email containing the share link
2. A separate email containing the access password

#### Error Responses

| Status | Cause |
|---|---|
| 400 | Missing/invalid `nodeRef`, zero expiry, invalid `accessType`, `SECURE` with no emails |
| 403 | Caller lacks READ permission on the node |
| 404 | Node does not exist |

---

### 2. Resolve / Access a Share Link

**`GET /alfresco/service/api/secure-sharing/share-links/{token}`**

No Alfresco authentication required. Access control is enforced by the service layer.

#### Request

```http
GET /alfresco/service/api/secure-sharing/share-links/f47ac10b-...?email=alice@example.com&password=Xk9mPqR3tZ8w
```

| Parameter | Required | Description |
|---|---|---|
| `email` | For `SECURE` links | Must match an address in `allowedEmails` |
| `password` | For `SECURE` links | Password delivered via email |

#### Response — 200 OK

```json
{
  "name":       "contract.pdf",
  "mimeType":   "application/pdf",
  "size":       204800,
  "nodeRef":    "workspace://SpacesStore/3f8e2b1a-...",
  "contentUrl": "/alfresco/service/api/node/content/workspace/SpacesStore/3f8e2b1a-.../contract.pdf",
  "accessType": "SECURE",
  "oneTimeUse": true,
  "expiryDate": "2026-05-27T12:00:00.000+0000"
}
```

Use `contentUrl` to download the file (Alfresco authentication required for the content endpoint).

#### Error Responses

| Status | Cause |
|---|---|
| 403 | Email not in allowed list, or wrong password |
| 404 | Token not found |
| 410 | Link has expired, or one-time link already used |

---

## Configuration

Override the base URL used in share link emails (in `alfresco-global.properties` or your environment config):

```properties
secure.sharing.base.url=https://your-alfresco-host/alfresco
```

The default is `http://localhost:8080/alfresco`.

---

## Deployment

The feature is packaged as part of the platform JAR and included in the ACS Docker image automatically.

```bash
# Rebuild and redeploy the platform module
./run.sh reload_acs
```

For a full clean build:

```bash
./run.sh build_start
```

The JAR is assembled under `alfresco-secure-sharing-platform/target/` and added to the Docker image via `alfresco-secure-sharing-platform-docker`.

### Running unit tests only

```bash
mvn test -pl alfresco-secure-sharing-platform
```

# Alfresco AIO Project - SDK 4.11.0

This is an All-In-One (AIO) project for Alfresco SDK 4.11.0.

Run with `./run.sh build_start` or `./run.bat build_start` and verify that it

 * Runs Alfresco Content Service (ACS)
 * Runs Alfresco Share
 * Runs Alfresco Search Service (ASS)
 * Runs PostgreSQL database
 * Deploys the JAR assembled modules
 
All the services of the project are now run as docker containers. The run script offers the next tasks:

 * `build_start`. Build the whole project, recreate the ACS and Share docker images, start the dockerised environment composed by ACS, Share, ASS and 
 PostgreSQL and tail the logs of all the containers.
 * `build_start_it_supported`. Build the whole project including dependencies required for IT execution, recreate the ACS and Share docker images, start the 
 dockerised environment composed by ACS, Share, ASS and PostgreSQL and tail the logs of all the containers.
 * `start`. Start the dockerised environment without building the project and tail the logs of all the containers.
 * `stop`. Stop the dockerised environment.
 * `purge`. Stop the dockerised container and delete all the persistent data (docker volumes).
 * `tail`. Tail the logs of all the containers.
 * `reload_share`. Build the Share module, recreate the Share docker image and restart the Share container.
 * `reload_acs`. Build the ACS module, recreate the ACS docker image and restart the ACS container.
 * `build_test`. Build the whole project, recreate the ACS and Share docker images, start the dockerised environment, execute the integration tests from the
 `integration-tests` module and stop the environment.
 * `test`. Execute the integration tests (the environment must be already started).

# Few things to notice

 * No parent pom
 * No WAR projects, the jars are included in the custom docker images
 * No runner project - the Alfresco environment is now managed through [Docker](https://www.docker.com/)
 * Standard JAR packaging and layout
 * Works seamlessly with Eclipse and IntelliJ IDEA
 * JRebel for hot reloading, JRebel maven plugin for generating rebel.xml [JRebel integration documentation]
 * AMP as an assembly
 * Persistent test data through restart thanks to the use of Docker volumes for ACS, ASS and database data
 * Integration tests module to execute tests against the final environment (dockerised)
 * Resources loaded from META-INF
 * Web Fragment (this includes a sample servlet configured via web fragment)

# TODO

  * Abstract assembly into a dependency so we don't have to ship the assembly in the archetype
  * Functional/remote unit tests

---