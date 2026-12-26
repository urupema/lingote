<!--

    Sonatype Nexus (TM) Open Source Version
    Copyright (c) 2008-present Sonatype, Inc.
    All rights reserved. Includes the third-party code listed at http://links.sonatype.com/products/nexus/oss/attributions.

    This program and the accompanying materials are made available under the terms of the Eclipse Public License Version 1.0,
    which accompanies this distribution and is available at http://www.eclipse.org/legal/epl-v10.html.

    Sonatype Nexus (TM) Professional Version is available from Sonatype, Inc. "Sonatype" and "Sonatype Nexus" are trademarks
    of Sonatype, Inc. Apache Maven is a trademark of the Apache Software Foundation. M2eclipse is a trademark of the
    Eclipse Foundation. All other trademarks are the property of their respective owners.

-->
# Lingote

Lingote is a community fork of the **Open Source Software (OSS) edition** of
[Sonatype Nexus Repository](https://github.com/sonatype/nexus-public). This
fork is based on upstream release `3.76.1-01` and retains the upstream OSS
codebase and its applicable notices and license terms.

## Downloadable Bundles

 See: https://www.sonatype.com/download-oss-sonatype

## Support

Using Sonatype Nexus Repository OSS and need to report an issue? [Open an issue here](https://github.com/sonatype/nexus-public/issues)

Sonatype Nexus Repository Pro customers can use https://support.sonatype.com/.
 
## Build Requirements

Builds use Apache Maven and require Java 17. Apache Maven wrapper scripts are included in the source tree.

### Configuring Maven for SNAPSHOT Dependencies

Following best practices, the nexus-public POM does not include any root `<repositories>` elements.

## Building From Source

Released versions are tagged and branched using a name of the form `release-{version}`. For example: `release-3.72.0-04`

To build a tagged release, first fetch all tags:

```shell
git fetch --tags
```

Then checkout the remote branch you want. For example:

```shell
git checkout -b release-3.72.0-04 origin/release-3.72.0-04 --
```

Then build using the included Maven wrapper script. For example:

```shell
./mvnw clean install -Dpublic
```

The `public` property is required outside of Sonatype's internal infrastructure.

## Running

To run Nexus Repository, after building, unzip the assembly and start the server:

    unzip -d target assemblies/lingote-base-template/target/lingote-base-template-*.zip
    ./target/lingote-base-template-*/bin/nexus console

The `lingote-base-template` assembly is based on the upstream Nexus Repository OSS distribution.

### Docker Compose

Prepare the image context from the Maven assembly, then build and start Lingote:

```shell
./packaging/oci/prepare-compose-context.sh
docker compose up --build -d
docker compose ps
```

The Compose service runs as UID/GID `200`, persists the complete data directory
in the named volume `lingote-data`, publishes the REST service on port `8081`
and maps Docker repository traffic to port `5000`. The bootstrap creates the
Docker hosted repository. It also creates the `npm-proxy`/`npm-public` and
`pypi-proxy`/`pypi-public` repositories when their recipes are installed. The
assembly includes Docker, Maven, Raw, npm and PyPI support. PyPI supports
hosted, proxy and group repositories, including `pip` installs from the Simple
index. The legacy XML-RPC `pip search` endpoint is not provided. The container
health check uses `/service/rest/v1/status`; graceful shutdown allows 120
seconds.

Read the generated first-run administrator password with
`docker compose exec lingote cat /lingote-data/admin.password`.
`docker compose down` keeps the data volume; `docker compose down --volumes`
removes it.

This Compose setup runs one Lingote instance with the embedded H2 datastore.
It is for local use and does not provide active/active availability.

## Security and Kubernetes

See [security status, vulnerability scanning, and Kubernetes availability limits](SEGURANCA-HA.md).

## License

This project is licensed under the Eclipse Public License - v 1.0, you can read the full text [here](LICENSE.txt)

## Getting help

Looking to contribute to our code but need some help? There's a few ways to get information or our attention:

* Check out the [Nexus3](http://stackoverflow.com/questions/tagged/nexus3) tag on Stack Overflow
* Check out the [Nexus Repository User List](https://groups.google.com/a/glists.sonatype.com/forum/?hl=en#!forum/nexus-users)
* Connect with [@sonatypeDev](https://twitter.com/sonatypeDev) on Twitter
