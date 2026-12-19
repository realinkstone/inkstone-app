package moe.boundless.data.servers.opds

internal const val OPDS_BASE = "http://192.168.1.20:8083/opds"
internal const val OPDS_ORIGIN = "http://192.168.1.20:8083"

private const val HEAD =
    """<?xml version="1.0" encoding="UTF-8"?><feed xmlns="http://www.w3.org/2005/Atom" xmlns:opds="http://opds-spec.org/2010/catalog" xmlns:pse="http://vaemendis.net/opds-pse/ns" xmlns:dc="http://purl.org/dc/terms/">"""

internal val atomRoot =
    HEAD +
        """<title>Calibre Library</title>
<link rel="self" href="/opds" type="application/atom+xml;profile=opds-catalog;kind=navigation"/>
<link rel="search" href="/opds/osd" type="application/opensearchdescription+xml"/>
<entry><title>Recently added</title><id>new</id><link rel="http://opds-spec.org/sort/new" href="/opds/new" type="application/atom+xml;profile=opds-catalog;kind=acquisition"/></entry>
<entry><title>Authors</title><id>authors</id><link rel="subsection" href="/opds/authors" type="application/atom+xml;profile=opds-catalog;kind=navigation"/></entry>
</feed>"""

internal val openSearch =
    """<?xml version="1.0"?><OpenSearchDescription xmlns="http://a9.com/-/spec/opensearch/1.1/"><ShortName>Calibre</ShortName><Url type="application/atom+xml" template="/opds/search/{searchTerms}"/></OpenSearchDescription>"""

internal val atomBooks =
    HEAD +
        """<title>Recently added</title>
<link rel="next" href="/opds/new?offset=60" type="application/atom+xml;profile=opds-catalog"/>
<entry><id>urn:uuid:1</id><title>Dune</title><author><name>Frank Herbert</name></author><summary>Spice &amp; sand.</summary>
<link rel="http://opds-spec.org/image" href="/cover/1.jpg" type="image/jpeg"/>
<link rel="http://opds-spec.org/image/thumbnail" href="/thumb/1.jpg" type="image/jpeg"/>
<link rel="http://opds-spec.org/acquisition" href="/get/1.pdf" type="application/pdf"/>
<link rel="http://opds-spec.org/acquisition/open-access" href="/get/1.epub" type="application/epub+zip"/>
<link rel="alternate" href="/opds/book/1" type="application/atom+xml;type=entry;profile=opds-catalog"/>
</entry>
<entry><id>urn:uuid:2</id><title>Pages</title>
<link rel="http://vaemendis.net/opds-pse/stream" type="image/jpeg" href="/pse/2/{pageNumber}?w={maxWidth}" pse:count="3"/>
<link rel="http://opds-spec.org/acquisition" href="/get/2.cbz" type="application/vnd.comicbook+zip"/>
<link rel="x-stanza-cover-image-thumbnail" href="/thumb/2.jpg" type="image/jpeg"/>
</entry>
<entry><id>urn:uuid:3</id><title>Berserk</title>
<link rel="subsection" href="/opds/series/9" type="application/atom+xml;profile=opds-catalog;kind=acquisition"/>
<link rel="http://opds-spec.org/image/thumbnail" href="/thumb/s9.jpg" type="image/jpeg"/>
</entry>
<entry><id>urn:uuid:4</id><title>Rar only</title>
<link rel="http://opds-spec.org/acquisition" href="/get/4.cbr" type="application/x-cbr"/>
</entry>
<entry><id>urn:uuid:5</id><title>Sample only</title>
<link rel="http://opds-spec.org/acquisition/sample" href="/get/5.epub" type="application/epub+zip"/>
</entry>
</feed>"""

internal val atomSeries =
    HEAD +
        """<title>Berserk</title>
<entry><id>b1</id><title>Berserk 1</title>
<link rel="http://opds-spec.org/acquisition" href="/get/b1.cbz" type="application/vnd.comicbook+zip"/>
</entry>
<entry><id>b2</id><title>Berserk 2</title>
<link rel="http://opds-spec.org/acquisition" href="/get/b2.cbz" type="application/vnd.comicbook+zip"/>
</entry>
</feed>"""

internal val atomSeriesOfVolumes =
    HEAD +
        """<title>Saga</title>
<entry><id>v1</id><title>Volume 1</title><link rel="subsection" href="/opds/volume/1" type="application/atom+xml;profile=opds-catalog;kind=acquisition"/></entry>
</feed>"""

internal val atomVolume =
    HEAD +
        """<title>Volume 1</title>
<entry><id>c1</id><title>Saga 1</title><link rel="http://opds-spec.org/acquisition" href="/get/c1.epub" type="application/epub+zip"/></entry>
</feed>"""

internal val opdsTwo =
    """{"metadata":{"title":"Stump","numberOfItems":3},
"links":[{"rel":"self","href":"/opds/v2.0","type":"application/opds+json"},
{"rel":"search","href":"/opds/v2.0/search{?query}","type":"application/opds+json","templated":true},
{"rel":"next","href":"/opds/v2.0/new?page=2","type":"application/opds+json"}],
"navigation":[{"title":"Latest","href":"/opds/v2.0/latest","type":"application/opds+json","rel":"subsection"},
{"title":"Libraries","href":"/opds/v2.0/libraries","type":"application/opds+json"}],
"publications":[{"metadata":{"title":"Vol 1","author":[{"name":"A"},{"name":"B"}],"description":"d","identifier":"urn:1"},
"links":[{"rel":"http://opds-spec.org/acquisition","href":"/f/1.epub","type":"application/epub+zip"},
{"rel":"http://vaemendis.net/opds-pse/stream","href":"/p/1/{pageNumber}","type":"image/jpeg","properties":{"numberOfItems":12}}],
"images":[{"href":"/img/1-small.jpg","type":"image/jpeg","width":100},{"href":"/img/1.jpg","type":"image/jpeg","width":800}]}]}"""
