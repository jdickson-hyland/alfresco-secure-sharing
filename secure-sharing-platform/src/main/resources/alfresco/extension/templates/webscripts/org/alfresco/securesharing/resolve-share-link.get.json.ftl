<#if errorCode??>
{
  "error": {
    "statusCode": ${errorCode?c},
    "message": ${errorMessage?json_string}
  }
}
<#else>
{
  "name": "${(link.documentName!'')?json_string}",
  "mimeType": "${(link.mimeType!'')?json_string}",
  "size": ${link.size?c},
  "nodeRef": "${link.nodeRef?json_string}",
  "contentUrl": "/alfresco/service/api/node/content/${link.nodeRef?replace('://','/')?replace('//','/')}/${(link.documentName!'')?url('UTF-8')}",
  "accessType": "${link.accessType?json_string}",
  "oneTimeUse": ${link.oneTimeUse?string("true","false")},
  "expiryDate": "${link.expiryDate?datetime?string("yyyy-MM-dd'T'HH:mm:ss.SSSZ")}"
}
</#if>
