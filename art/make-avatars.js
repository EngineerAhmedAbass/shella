const {createAvatar}=require('@dicebear/core');const {avataaars}=require('@dicebear/collection');const fs=require('fs');
// Run: npm i @dicebear/core@9.4.2 @dicebear/collection@9.4.2 && node art/make-avatars.js
// Each character: [emoji for older apps, options]. Fixed choices so everyone sees the same faces.
const BG=[["ffd5b8","f7a989"],["b8e6e0","6cc3b8"],["fde7a3","f5c451"],["d9d0f5","a898e6"],["c4e2fb","85bdf0"],["f9c9d6","ee93ac"],["d4ecc0","9fd07e"],["f3dcc0","dcb184"]];
const S={dark:"614335",brown:"ae5d29",tan:"d08b5b",light:"edb98a",pale:"ffdbb4"};
const H={black:"2c1b18",dark:"4a312c",brown:"724133",auburn:"a55728",blond:"d6b370",grey:"e8e1e1",red:"c93305"};
const C=["262e33","5199e4","25557c","ff5c5c","a7ffc4","ffafb9","3c4f5c","65c9ff","ffffb1","e6e6e6","ff488e","929598"];
const M=(top,hair,skin,o={})=>({top:[top],hairColor:[H[hair]],skinColor:[S[skin]],...o});
const people=[
 ["👨",M("shortFlat","black","tan",{accessories:["prescription02"],facialHair:["beardLight"],facialHairColor:[H.black],clothing:["blazerAndShirt"]})],
 ["👩",M("hijab","black","light",{hatColor:["ff488e"],clothing:["shirtScoopNeck"]})],
 ["🧔",M("theCaesar","dark","brown",{facialHair:["beardMajestic"],facialHairColor:[H.dark],clothing:["hoodie"]})],
 ["👩",M("bob","brown","pale",{accessories:["round"],clothing:["collarAndSweater"]})],
 ["👴",M("sides","grey","tan",{accessories:["prescription01"],facialHair:["moustacheFancy"],facialHairColor:[H.grey],clothing:["blazerAndSweater"]})],
 ["👵",M("bun","grey","light",{accessories:["round"],clothing:["collarAndSweater"]})],
 ["👦",M("shortWaved","brown","light",{clothing:["graphicShirt"],clothingGraphic:["pizza"],mouth:["twinkle"]})],
 ["👧",M("curvy","auburn","pale",{clothing:["overall"],eyes:["happy"]})],
 ["😎",M("shortRound","black","dark",{accessories:["wayfarers"],facialHair:["beardMedium"],facialHairColor:[H.black],clothing:["shirtVNeck"]})],
 ["👩",M("hijab","black","tan",{hatColor:["25557c"],accessories:["prescription02"],clothing:["blazerAndShirt"]})],
 ["👨",M("shortCurly","black","brown",{accessories:["kurt"],clothing:["shirtCrewNeck"]})],
 ["👩",M("longButNotTooLong","blond","pale",{clothing:["shirtScoopNeck"],eyes:["wink"]})],
 ["🧔",M("shortFlat","black","light",{facialHair:["beardMedium"],facialHairColor:[H.black],accessories:["prescription01"],clothing:["collarAndSweater"]})],
 ["👩",M("bigHair","black","dark",{clothing:["blazerAndSweater"],accessories:["round"]})],
 ["👨",M("theCaesarAndSidePart","red","pale",{clothing:["hoodie"],eyes:["happy"]})],
 ["👩",M("straight01","dark","tan",{clothing:["shirtVNeck"],accessories:["prescription02"]})],
 ["👴",M("shortFlat","grey","brown",{facialHair:["beardMajestic"],facialHairColor:[H.grey],clothing:["blazerAndShirt"]})],
 ["👵",M("hijab","black","tan",{hatColor:["929598"],accessories:["prescription01"],clothing:["collarAndSweater"]})],
 ["👨",M("frizzle","brown","tan",{facialHair:["moustacheMagnum"],facialHairColor:[H.brown],clothing:["shirtCrewNeck"]})],
 ["👩",M("curly","brown","light",{clothing:["hoodie"],eyes:["happy"]})],
 ["👨",M("turban","black","brown",{hatColor:["ff5c5c"],facialHair:["beardMedium"],facialHairColor:[H.black],clothing:["blazerAndShirt"]})],
 ["👩",M("miaWallace","black","pale",{clothing:["blazerAndSweater"]})],
 ["👦",M("winterHat02","brown","tan",{hatColor:["65c9ff"],clothing:["hoodie"],mouth:["tongue"]})],
 ["👧",M("straightAndStrand","blond","light",{accessories:["round"],clothing:["shirtCrewNeck"],eyes:["happy"]})],
];
const out=people.map(([emo,o],i)=>{
 const svg=createAvatar(avataaars,{seed:"fam"+i,style:["circle"],backgroundType:["gradientLinear"],backgroundColor:BG[i%BG.length],backgroundRotation:[135],
   eyes:["default"],eyebrows:["defaultNatural"],mouth:["smile"],clothesColor:[C[i%C.length]],accessoriesColor:["262e33"],
   accessoriesProbability:o.accessories?100:0,facialHairProbability:o.facialHair?100:0,topProbability:100,...o}).toString();
 return {emo,svg};
});
// The game page gets these inlined at build time (see build.sh).
fs.writeFileSync(__dirname+'/../web/avatars.js',"// Player portraits (avataaars by Pablo Stanley, free for personal and commercial use), made by art/make-avatars.js.\n"
 +"const PIC_EMO="+JSON.stringify(out.map(a=>a.emo))+";\nconst PIC_SVG="+JSON.stringify(out.map(a=>a.svg))+";\n");
console.log(out.length,'avatars, total',Math.round(out.reduce((t,a)=>t+a.svg.length,0)/1024),'KB');
